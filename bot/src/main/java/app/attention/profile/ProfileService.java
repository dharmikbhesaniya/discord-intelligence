package app.attention.profile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores the Attention Profile as explicit rules (blueprint §7 attention_rule). One rule row per
 * (kind, action) holding a list, so a member's whole profile is a handful of rows. Callers check
 * enrollment first; this service validates content (V-RULE-01, 04, 05).
 */
@Service
public class ProfileService {

	public static final int MAX_TOPICS = 25;
	public static final int MAX_CHANNELS_PER_LEVEL = 25;
	public static final double TOPIC_WEIGHT = 0.8;
	public static final double KEYWORD_WEIGHT = 0.8;
	public static final double EVENT_TYPE_WEIGHT = 0.6;

	/** A channel the member picked, with whether they can currently see it (computed from live Discord state). */
	public record ChannelChoice(long id, String mention, boolean visibleToMember) {
	}

	private final JdbcClient jdbc;
	private final AuditLog audit;
	private final TopicCatalog topics;
	private final ApplicationEventPublisher events;
	private final JsonMapper json = JsonMapper.builder().build();

	ProfileService(JdbcClient jdbc, AuditLog audit, TopicCatalog topics, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.topics = topics;
		this.events = events;
	}

	/** A member's settings as they set them (for showing and editing): snoozed rules listed, temporary interests apart. */
	public Profile profile(long guildId, long userId) {
		return load(guildId, List.of(userId), false).getOrDefault(userId, Profile.empty());
	}

	/** Profiles of many members in one query (for compiling a server's rule index). Members without rules are absent. */
	public Map<Long, Profile> profiles(long guildId, java.util.Collection<Long> userIds) {
		return load(guildId, userIds, true);
	}

	/**
	 * @param forMatching DEV-28: what matches messages now: without snoozed rules and kinds, with temporary interests
	 *                    that haven't expired added to the watched topics and keywords
	 */
	private Map<Long, Profile> load(long guildId, java.util.Collection<Long> userIds, boolean forMatching) {
		Map<Long, Map<String, JsonNode>> byUser = new HashMap<>();
		Map<Long, Set<String>> tempTopics = new HashMap<>();
		Map<Long, List<String>> tempKeywords = new HashMap<>();
		Map<Long, List<CustomRule>> customByUser = new HashMap<>();
		Map<Long, List<CustomKind>> kindsByUser = new HashMap<>();
		if (userIds.isEmpty()) {
			return Map.of();
		}
		jdbc.sql("""
				select user_id, kind, action, condition::text, rule_id,
				       coalesce(snoozed_until > now(), false), coalesce(expires_at <= now(), false) from attention_rule
				where guild_id = :g and user_id in (:u) and enabled order by created_at, rule_id""")
				.param("g", guildId).param("u", userIds)
				.query(rs -> {
					long user = rs.getLong(1);
					JsonNode condition = json.readTree(rs.getString(4));
					boolean snoozed = rs.getBoolean(6), expired = rs.getBoolean(7);
					if ("TEMPORARY".equals(rs.getString(2))) {
						if (forMatching && !expired) {
							String value = condition.get("value").asString();
							if ("TOPIC".equals(condition.get("type").asString())) {
								tempTopics.computeIfAbsent(user, k -> new LinkedHashSet<>()).add(value);
							}
							else {
								tempKeywords.computeIfAbsent(user, k -> new ArrayList<>()).add(value);
							}
							byUser.computeIfAbsent(user, k -> new HashMap<>());
						}
						return;
					}
					if (forMatching && snoozed) {
						return;                                                    // DEV-28: snoozed: doesn't match until it ends
					}
					if ("CUSTOM_KIND".equals(rs.getString(2))) {
						kindsByUser.computeIfAbsent(user, k -> new ArrayList<>()).add(new CustomKind(rs.getObject(5, java.util.UUID.class),
								condition.get("name").asString(), strings(condition, "phrases"),
								!condition.has("following") || condition.get("following").asBoolean()));
						byUser.computeIfAbsent(user, k -> new HashMap<>());
					}
					else if ("COMPOSITE".equals(rs.getString(2))) {
						customByUser.computeIfAbsent(user, k -> new ArrayList<>())
								.add(toRule(rs.getObject(5, java.util.UUID.class), rs.getString(3), condition));
						byUser.computeIfAbsent(user, k -> new HashMap<>());
					}
					else {
						byUser.computeIfAbsent(user, k -> new HashMap<>()).put(rs.getString(2) + "/" + rs.getString(3), condition);
					}
				});
		Map<Long, Profile> out = new HashMap<>();
		byUser.forEach((user, rules) -> {
			Profile base = toProfile(rules, customByUser.getOrDefault(user, List.of()), kindsByUser.getOrDefault(user, List.of()));
			Set<String> topicsNow = tempTopics.getOrDefault(user, Set.of());
			List<String> keywordsNow = tempKeywords.getOrDefault(user, List.of());
			if (topicsNow.isEmpty() && keywordsNow.isEmpty()) {
				out.put(user, base);
				return;
			}
			Set<String> t = new LinkedHashSet<>(base.topics());
			topicsNow.stream().filter(x -> !base.mutedTopics().contains(x)).forEach(t::add);        // muted still wins
			List<String> k = new ArrayList<>(base.keywords());
			keywordsNow.stream().filter(x -> !k.contains(x) && !base.alwaysKeywords().contains(x)).forEach(k::add);
			out.put(user, new Profile(t, base.mutedTopics(), k, base.alwaysKeywords(), base.channels(), base.eventTypes(), base.rules(),
					base.customKinds()));
		});
		return out;
	}

	private CustomRule toRule(java.util.UUID id, String action, JsonNode c) {
		Set<Long> channels = new LinkedHashSet<>();
		strings(c, "channel_ids").forEach(ch -> channels.add(Long.parseLong(ch)));
		return new CustomRule(id, c.get("name").asString(), strings(c, "phrases"), c.has("all") && c.get("all").asBoolean(),
				new LinkedHashSet<>(strings(c, "topics")), new LinkedHashSet<>(strings(c, "event_types")), channels,
				CustomRule.Action.fromStored(action));
	}

	/** The member's custom rules in this server, oldest first. */
	public List<CustomRule> rules(long guildId, long userId) {
		return profile(guildId, userId).rules();
	}

	/**
	 * Save a new custom rule (P62). Channels must be ones the member can see now (V-RULE-04); topics must exist in
	 * this server. Returns the saved rule.
	 */
	@Transactional
	public CustomRule addRule(long guildId, long userId, CustomRule rule, List<ChannelChoice> channels) {
		rule.validate();
		checkTopics(guildId, rule.topics());
		List<String> hidden = channels.stream().filter(c -> !c.visibleToMember()).map(ChannelChoice::mention).toList();
		if (!hidden.isEmpty()) {
			throw new UserError("You can only use channels you can see. Not saved: " + String.join(", ", hidden));
		}
		List<String> phrases = Keywords.parse(String.join(",", rule.phrases()));
		long existing = jdbc.sql("select count(*) from attention_rule where guild_id = ? and user_id = ? and kind = 'COMPOSITE'")
				.params(guildId, userId).query(Long.class).single();
		if (existing >= CustomRule.MAX_PER_MEMBER) {
			throw new UserError("You can have at most " + CustomRule.MAX_PER_MEMBER + " rules. Delete one first.");
		}
		// DEV-14: the same rule twice is refused rather than stored again.
		Set<Long> channelIds = channels.stream().map(ChannelChoice::id).collect(java.util.stream.Collectors.toSet());
		CustomRule candidate = new CustomRule(null, rule.name(), phrases, rule.allPhrases(), rule.topics(), rule.eventTypes(), channelIds,
				rule.action());
		for (CustomRule r : rules(guildId, userId)) {
			if (sameRule(r, candidate)) {
				throw new UserError("You already have this rule: " + r.describe() + ".");
			}
		}
		Map<String, Object> condition = new java.util.LinkedHashMap<>();
		condition.put("name", rule.name().strip());
		condition.put("phrases", phrases);
		condition.put("all", rule.allPhrases());
		condition.put("topics", rule.topics());
		condition.put("event_types", rule.eventTypes());
		condition.put("channel_ids", channels.stream().map(c -> String.valueOf(c.id())).toList());
		events.publishEvent(new ProfileChanged(guildId, userId));
		java.util.UUID id = jdbc.sql("""
				insert into attention_rule (guild_id, user_id, kind, condition, action, weight)
				values (?, ?, 'COMPOSITE', ?::jsonb, ?, ?) returning rule_id""")
				.params(guildId, userId, json.writeValueAsString(condition), rule.action().storedAs,
						rule.action() == CustomRule.Action.NEVER ? null : KEYWORD_WEIGHT)
				.query(java.util.UUID.class).single();
		audit.record(guildId, userId, "RULE_ADDED", Map.of("action", rule.action().name(), "phrases", phrases.size(),
				"topics", rule.topics().size(), "event_types", rule.eventTypes().size(), "channels", channels.size()));
		return new CustomRule(id, rule.name().strip(), phrases, rule.allPhrases(), rule.topics(), rule.eventTypes(),
				new LinkedHashSet<>(channels.stream().map(ChannelChoice::id).toList()), rule.action());
	}

	/**
	 * DEV-14: what would silently overrule this rule, or be silenced by it, as plain warnings (empty = none). Only things
	 * that share something specific with the rule count: a word, topic, kind or channel, with no part where both are set
	 * and differ. A "never" rule meeting a "notify"/"important" rule; a muted topic or ignored channel meeting a rule that
	 * wants alerts; a "never" rule meeting an always-notify keyword. Watching a topic is not an override.
	 */
	public List<String> conflicts(long guildId, long userId, CustomRule rule, Set<Long> channelIds) {
		Profile p = profile(guildId, userId);
		CustomRule mine = new CustomRule(null, rule.name(), Keywords.parse(String.join(",", rule.phrases())), rule.allPhrases(), rule.topics(),
				rule.eventTypes(), channelIds, rule.action());
		boolean never = mine.action() == CustomRule.Action.NEVER;
		List<String> out = new java.util.ArrayList<>();
		for (CustomRule r : p.rules()) {
			boolean otherNever = r.action() == CustomRule.Action.NEVER;
			if (never == otherNever || !overlap(mine, r)) {
				continue;
			}
			out.add(otherNever
					? "⚠️ Your rule “" + r.name() + "” (never notify me) covers some of the same messages, and *never* wins: those won't reach you."
					: "⚠️ This *never* rule will silence your rule “" + r.name() + "” (" + r.action().label + ") for messages that match both.");
		}
		if (!never) {
			mine.topics().stream().filter(p.mutedTopics()::contains).sorted()
					.forEach(t -> out.add("⚠️ You muted the topic **" + t + "**; a muted topic wins, so this rule won't fire for it."));
			channelIds.stream().filter(id -> p.channels().get(id) == Profile.ChannelLevel.IGNORE).sorted()
					.forEach(id -> out.add("⚠️ You marked <#" + id + "> as ignored; ignored channels win, so this rule won't fire there."));
		}
		else {
			mine.phrases().stream().filter(w -> p.alwaysKeywords().stream().anyMatch(a -> a.equalsIgnoreCase(w)))
					.forEach(w -> out.add("⚠️ This *never* rule will silence your always-notify keyword “" + w + "” for messages that match both."));
		}
		return out;
	}

	/** DEV-14: both rules can match the same message: they share a specific part and no part is set on both but different. */
	private static boolean overlap(CustomRule a, CustomRule b) {
		Set<String> pa = lower(a.phrases()), pb = lower(b.phrases());
		boolean shares = intersects(pa, pb) || intersects(a.topics(), b.topics()) || intersects(a.eventTypes(), b.eventTypes())
				|| intersects(a.channels(), b.channels());
		boolean clash = (!pa.isEmpty() && !pb.isEmpty() && !intersects(pa, pb))
				|| (!a.topics().isEmpty() && !b.topics().isEmpty() && !intersects(a.topics(), b.topics()))
				|| (!a.eventTypes().isEmpty() && !b.eventTypes().isEmpty() && !intersects(a.eventTypes(), b.eventTypes()))
				|| (!a.channels().isEmpty() && !b.channels().isEmpty() && !intersects(a.channels(), b.channels()));
		return shares && !clash;
	}

	private static boolean sameRule(CustomRule a, CustomRule b) {
		return lower(a.phrases()).equals(lower(b.phrases())) && a.allPhrases() == b.allPhrases() && a.topics().equals(b.topics())
				&& a.eventTypes().equals(b.eventTypes()) && a.channels().equals(b.channels()) && a.action() == b.action();
	}

	private static Set<String> lower(java.util.Collection<String> words) {
		return words.stream().map(w -> w.strip().toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
	}

	private static <T> boolean intersects(Set<T> a, Set<T> b) {
		return a.stream().anyMatch(b::contains);
	}

	@Transactional
	public boolean removeRule(long guildId, long userId, java.util.UUID ruleId) {
		events.publishEvent(new ProfileChanged(guildId, userId));
		int n = jdbc.sql("delete from attention_rule where guild_id = ? and user_id = ? and kind = 'COMPOSITE' and rule_id = ?")
				.params(guildId, userId, ruleId).update();
		if (n > 0) {
			audit.record(guildId, userId, "RULE_REMOVED", Map.of());
		}
		return n > 0;
	}

	/**
	 * Add a member's own kind of message (P67). The name can't reuse a built-in kind or another of their kinds; words are
	 * parsed like keywords. New kinds are followed straight away.
	 */
	@Transactional
	public CustomKind addCustomKind(long guildId, long userId, String rawName, String rawWords) {
		String name = rawName == null ? "" : rawName.strip().replaceAll("\\s+", " ");
		if (name.isEmpty() || name.length() > CustomKind.MAX_NAME) {
			throw new UserError("A kind's name must be 1–" + CustomKind.MAX_NAME + " characters.");
		}
		String lower = name.toLowerCase(java.util.Locale.ROOT);
		boolean builtIn = EventTypes.LABELS.entrySet().stream()
				.anyMatch(e -> e.getKey().equalsIgnoreCase(name) || e.getValue().toLowerCase(java.util.Locale.ROOT).equals(lower));
		if (builtIn) {
			throw new UserError("“" + name + "” is already a built-in kind of message — tick it instead.");
		}
		List<CustomKind> existing = profile(guildId, userId).customKinds();
		if (existing.stream().anyMatch(k -> k.name().equalsIgnoreCase(name))) {
			throw new UserError("You already have a kind called “" + name + "”.");
		}
		if (existing.size() >= CustomKind.MAX_PER_MEMBER) {
			throw new UserError("You can have at most " + CustomKind.MAX_PER_MEMBER + " kinds of your own. Remove one first.");
		}
		List<String> phrases = Keywords.parse(rawWords);
		if (phrases.isEmpty()) {
			throw new UserError("Add at least one word or phrase that means “" + name + "”.");
		}
		if (phrases.size() > CustomKind.MAX_PHRASES) {
			throw new UserError("A kind can have at most " + CustomKind.MAX_PHRASES + " words or phrases.");
		}
		Map<String, Object> condition = new java.util.LinkedHashMap<>();
		condition.put("name", name);
		condition.put("phrases", phrases);
		condition.put("following", true);
		events.publishEvent(new ProfileChanged(guildId, userId));
		java.util.UUID id = jdbc.sql("""
				insert into attention_rule (guild_id, user_id, kind, condition, action, weight)
				values (?, ?, 'CUSTOM_KIND', ?::jsonb, 'BOOST', ?) returning rule_id""")
				.params(guildId, userId, json.writeValueAsString(condition), EVENT_TYPE_WEIGHT).query(java.util.UUID.class).single();
		audit.record(guildId, userId, "CUSTOM_KIND_ADDED", Map.of("phrases", phrases.size()));
		return new CustomKind(id, name, phrases, true);
	}

	/** DEV-11: add one of the ready-made kinds as the member's own kind (same limits and checks as their own). */
	@Transactional
	public CustomKind addPresetKind(long guildId, long userId, String key) {
		KindPresets.Preset p = KindPresets.find(key).orElseThrow(() -> new UserError("Unknown ready-made kind."));
		return addCustomKind(guildId, userId, p.name(), String.join(", ", p.words()));
	}

	@Transactional
	public boolean removeCustomKind(long guildId, long userId, java.util.UUID kindId) {
		events.publishEvent(new ProfileChanged(guildId, userId));
		int n = jdbc.sql("delete from attention_rule where guild_id = ? and user_id = ? and kind = 'CUSTOM_KIND' and rule_id = ?")
				.params(guildId, userId, kindId).update();
		if (n > 0) {
			audit.record(guildId, userId, "CUSTOM_KIND_REMOVED", Map.of());
		}
		return n > 0;
	}

	/** Which of the member's own kinds they follow; the rest are kept but don't match. Unknown ids are ignored. */
	@Transactional
	public void setFollowedCustomKinds(long guildId, long userId, Set<java.util.UUID> following) {
		events.publishEvent(new ProfileChanged(guildId, userId));
		for (CustomKind k : profile(guildId, userId).customKinds()) {
			jdbc.sql("""
					update attention_rule set condition = jsonb_set(condition, '{following}', to_jsonb(?::boolean)), updated_at = now()
					where guild_id = ? and user_id = ? and kind = 'CUSTOM_KIND' and rule_id = ?""")
					.params(following.contains(k.id()), guildId, userId, k.id()).update();
		}
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("custom_kinds_followed", following.size()));
	}

	private Profile toProfile(Map<String, JsonNode> rules, List<CustomRule> custom, List<CustomKind> kinds) {
		Map<Long, Profile.ChannelLevel> channels = new HashMap<>();
		strings(rules.get("CHANNEL/BOOST"), "channel_ids").forEach(id -> channels.put(Long.parseLong(id), Profile.ChannelLevel.HIGH));
		strings(rules.get("CHANNEL/NEVER"), "channel_ids").forEach(id -> channels.put(Long.parseLong(id), Profile.ChannelLevel.IGNORE));
		return new Profile(new LinkedHashSet<>(strings(rules.get("TOPIC/BOOST"), "topics")),
				new LinkedHashSet<>(strings(rules.get("TOPIC/NEVER"), "topics")),
				strings(rules.get("KEYWORD/BOOST"), "keywords"), strings(rules.get("KEYWORD/ALWAYS"), "keywords"),
				channels, new LinkedHashSet<>(strings(rules.get("EVENT_TYPE/BOOST"), "event_types")), List.copyOf(custom), List.copyOf(kinds));
	}

	/**
	 * Watched and muted topics. A topic in both lists is muted (V-RULE-05: NEVER wins).
	 * @return a warning for the member, or null
	 */
	@Transactional
	public String setTopics(long guildId, long userId, Set<String> watch, Set<String> mute) {
		checkTopics(guildId, watch);
		checkTopics(guildId, mute);
		Set<String> effectiveWatch = new LinkedHashSet<>(watch);
		effectiveWatch.removeAll(mute);
		replace(guildId, userId, "TOPIC", "BOOST", Map.of("topics", effectiveWatch), TOPIC_WEIGHT);
		replace(guildId, userId, "TOPIC", "NEVER", Map.of("topics", mute), null);
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("topics", effectiveWatch.size(), "muted_topics", mute.size()));
		Set<String> both = new LinkedHashSet<>(watch);
		both.retainAll(mute);
		return both.isEmpty() ? null : "Muted wins, so these won't notify you: " + String.join(", ", both);
	}

	// ------------------------------------------------------------------ DEV-28: snooze and temporary interests

	/** Far enough ahead to mean "until I resume it". */
	static final Instant UNTIL_RESUMED = Instant.parse("9999-12-31T00:00:00Z");
	public static final int MAX_TEMPORARY = 10;
	public static final int MAX_TEMPORARY_DAYS = 30;

	/**
	 * Pause one of the member's own rules or kinds: it doesn't match until the time is up (or they resume it). Listed in their
	 * settings meanwhile. Matching picks the change up at once; the end takes effect within {@code RuleIndexCache.MAX_AGE}.
	 *
	 * @param duration null = until resumed
	 */
	@Transactional
	public Instant snoozeRule(long guildId, long userId, java.util.UUID ruleId, java.time.Duration duration) {
		Instant until = duration == null ? UNTIL_RESUMED : Instant.now().plus(duration);
		int n = jdbc.sql("""
				update attention_rule set snoozed_until = ?, updated_at = now()
				where guild_id = ? and user_id = ? and rule_id = ? and kind in ('COMPOSITE', 'CUSTOM_KIND')""")
				.params(java.sql.Timestamp.from(until), guildId, userId, ruleId).update();
		if (n == 0) {
			throw new UserError("That isn't one of your rules or kinds.");
		}
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("snoozed", ruleId.toString()));
		events.publishEvent(new ProfileChanged(guildId, userId));
		return until;
	}

	@Transactional
	public void resumeRule(long guildId, long userId, java.util.UUID ruleId) {
		int n = jdbc.sql("""
				update attention_rule set snoozed_until = null, updated_at = now()
				where guild_id = ? and user_id = ? and rule_id = ? and kind in ('COMPOSITE', 'CUSTOM_KIND')""")
				.params(guildId, userId, ruleId).update();
		if (n == 0) {
			throw new UserError("That isn't one of your rules or kinds.");
		}
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("resumed", ruleId.toString()));
		events.publishEvent(new ProfileChanged(guildId, userId));
	}

	/** The member's rules and kinds that are snoozed now, with when they match again. */
	public Map<java.util.UUID, Instant> snoozes(long guildId, long userId) {
		Map<java.util.UUID, Instant> out = new java.util.LinkedHashMap<>();
		jdbc.sql("""
				select rule_id, snoozed_until from attention_rule
				where guild_id = ? and user_id = ? and snoozed_until > now() order by snoozed_until""")
				.params(guildId, userId)
				.query((rs, i) -> out.put(rs.getObject(1, java.util.UUID.class), rs.getTimestamp(2).toInstant())).list();
		return out;
	}

	/** A topic or keyword the member follows for a few days only. */
	public record TemporaryInterest(java.util.UUID id, String type, String value, Instant until) {
	}

	/** Follow a topic or keyword for {@code days} (1–30); it stops by itself. */
	@Transactional
	public java.util.UUID addTemporary(long guildId, long userId, String type, String value, int days) {
		if (!"TOPIC".equals(type) && !"KEYWORD".equals(type)) {
			throw new UserError("Follow a topic or a keyword.");
		}
		if (days < 1 || days > MAX_TEMPORARY_DAYS) {
			throw new UserError("Follow it for 1 to " + MAX_TEMPORARY_DAYS + " days.");
		}
		String v;
		if ("TOPIC".equals(type)) {
			v = value == null ? "" : value.strip();
			checkTopics(guildId, Set.of(v));
		}
		else {
			List<String> parsed = Keywords.parse(value);
			if (parsed.size() != 1) {
				throw new UserError("Give one keyword or phrase.");
			}
			v = parsed.getFirst();
		}
		long existing = jdbc.sql("select count(*) from attention_rule where guild_id = ? and user_id = ? and kind = 'TEMPORARY' and expires_at > now()")
				.params(guildId, userId).query(Long.class).single();
		if (existing >= MAX_TEMPORARY) {
			throw new UserError("You can follow at most " + MAX_TEMPORARY + " things temporarily.");
		}
		java.util.UUID id = jdbc.sql("""
				insert into attention_rule (guild_id, user_id, kind, condition, action, expires_at)
				values (?, ?, 'TEMPORARY', ?::jsonb, 'BOOST', now() + make_interval(days => ?)) returning rule_id""")
				.params(guildId, userId, json.writeValueAsString(Map.of("type", type, "value", v)), days)
				.query(java.util.UUID.class).single();
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("temporary", type, "days", days));
		events.publishEvent(new ProfileChanged(guildId, userId));
		return id;
	}

	/** The member's temporary interests that haven't ended, soonest end first. */
	public List<TemporaryInterest> temporary(long guildId, long userId) {
		return jdbc.sql("""
				select rule_id, condition::text, expires_at from attention_rule
				where guild_id = ? and user_id = ? and kind = 'TEMPORARY' and expires_at > now() order by expires_at""")
				.params(guildId, userId)
				.query((rs, i) -> {
					JsonNode c = json.readTree(rs.getString(2));
					return new TemporaryInterest(rs.getObject(1, java.util.UUID.class), c.get("type").asString(), c.get("value").asString(),
							rs.getTimestamp(3).toInstant());
				}).list();
	}

	@Transactional
	public boolean removeTemporary(long guildId, long userId, java.util.UUID id) {
		int n = jdbc.sql("delete from attention_rule where guild_id = ? and user_id = ? and kind = 'TEMPORARY' and rule_id = ?")
				.params(guildId, userId, id).update();
		if (n > 0) {
			events.publishEvent(new ProfileChanged(guildId, userId));
		}
		return n > 0;
	}

	/** Temporary interests that ended are deleted (they no longer match anyway). */
	@org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT10M")
	void purgeExpiredTemporary() {
		jdbc.sql("delete from attention_rule where kind = 'TEMPORARY' and expires_at <= now()").update();
	}

	/** Watched keywords (BOOST) and always-notify keywords (ALWAYS). A keyword in both lists counts as always. */
	@Transactional
	public void setKeywords(long guildId, long userId, List<String> watch, List<String> always) {
		List<String> effectiveWatch = new ArrayList<>(watch);
		effectiveWatch.removeAll(always);
		replace(guildId, userId, "KEYWORD", "BOOST", Map.of("keywords", effectiveWatch), KEYWORD_WEIGHT);
		replace(guildId, userId, "KEYWORD", "ALWAYS", Map.of("keywords", always), null);
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("keywords", effectiveWatch.size(), "always_keywords", always.size()));
	}

	/** Important (HIGH) and ignored channels. V-RULE-04: only channels the member can see right now. */
	@Transactional
	public void setChannels(long guildId, long userId, List<ChannelChoice> high, List<ChannelChoice> ignore) {
		if (high.size() > MAX_CHANNELS_PER_LEVEL || ignore.size() > MAX_CHANNELS_PER_LEVEL) {
			throw new UserError("Pick at most " + MAX_CHANNELS_PER_LEVEL + " channels per list.");
		}
		List<String> hidden = new ArrayList<>();
		for (ChannelChoice c : concat(high, ignore)) {
			if (!c.visibleToMember()) {
				hidden.add(c.mention());
			}
		}
		if (!hidden.isEmpty()) {
			throw new UserError("You can only choose channels you can see. Not saved: " + String.join(", ", hidden));
		}
		Set<String> ignoreIds = ids(ignore);
		Set<String> highIds = ids(high);
		highIds.removeAll(ignoreIds);
		replace(guildId, userId, "CHANNEL", "BOOST", Map.of("channel_ids", highIds, "level", "HIGH"), null);
		replace(guildId, userId, "CHANNEL", "NEVER", Map.of("channel_ids", ignoreIds, "level", "IGNORE"), null);
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("important_channels", highIds.size(), "ignored_channels", ignoreIds.size()));
	}

	@Transactional
	public void setEventTypes(long guildId, long userId, Set<String> eventTypes) {
		for (String t : eventTypes) {
			if (!EventTypes.LABELS.containsKey(t)) {
				throw new UserError("Unknown event type: " + t);
			}
		}
		replace(guildId, userId, "EVENT_TYPE", "BOOST", Map.of("event_types", eventTypes), EVENT_TYPE_WEIGHT);
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("event_types", eventTypes.size()));
	}

	/** V-PRIV-03: removes every rule of this member in this server. Returns the number of rows deleted. */
	@Transactional
	public int deleteAll(long guildId, long userId) {
		events.publishEvent(new ProfileChanged(guildId, userId));
		return jdbc.sql("delete from attention_rule where guild_id = ? and user_id = ?").params(guildId, userId).update();
	}

	private void checkTopics(long guildId, Set<String> chosen) {
		if (chosen.size() > MAX_TOPICS) {
			throw new UserError("Pick at most " + MAX_TOPICS + " topics.");
		}
		for (String t : chosen) {
			if (!topics.contains(guildId, t)) {
				throw new UserError("Unknown topic: " + t);
			}
		}
	}

	/** Replace one (kind, action) rule; an empty list removes it. */
	private void replace(long guildId, long userId, String kind, String action, Map<String, ?> condition, Double weight) {
		events.publishEvent(new ProfileChanged(guildId, userId));
		jdbc.sql("delete from attention_rule where guild_id = ? and user_id = ? and kind = ? and action = ?")
				.params(guildId, userId, kind, action).update();
		boolean empty = condition.values().stream().anyMatch(v -> v instanceof java.util.Collection<?> c && c.isEmpty());
		if (empty) {
			return;
		}
		jdbc.sql("""
				insert into attention_rule (guild_id, user_id, kind, condition, action, weight)
				values (?, ?, ?, ?::jsonb, ?, ?)""")
				.params(guildId, userId, kind, json.writeValueAsString(condition), action, weight)
				.update();
	}

	private static List<String> strings(JsonNode node, String field) {
		if (node == null || node.get(field) == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		node.get(field).forEach(n -> out.add(n.asString()));
		return out;
	}

	private static Set<String> ids(List<ChannelChoice> choices) {
		Set<String> out = new LinkedHashSet<>();
		choices.forEach(c -> out.add(String.valueOf(c.id())));
		return out;
	}

	private static <T> List<T> concat(List<T> a, List<T> b) {
		List<T> out = new ArrayList<>(a);
		out.addAll(b);
		return out;
	}
}
