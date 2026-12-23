package app.attention.inbox;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

import app.attention.attention.DecisionView;
import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.JournalReader;
import app.attention.profile.EventTypes;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Feedback on notifications (F8). Feedback never changes settings by itself: a "Not useful" reason produces a
 * <b>suggestion</b> the member must apply explicitly (V-FB-03, policy gate D2). Stored per decision, latest wins
 * (V-FB-02); at most 30 per minute per member (V-FB-04). Used for tuning only as aggregate counts.
 */
@Service
public class FeedbackService {

	public enum Reason {
		NOT_RELEVANT("Not relevant to me"), TOO_FREQUENT("Too many notifications"), ALREADY_KNEW("I already knew"),
		WRONG_TOPIC("Wrong topic"), NOT_IMPORTANT("Not important enough"),
		/** DEV-15: the bot misread the message (its kind or urgency); recorded for tuning, changes no setting. */
		WRONG_CLASSIFICATION("Wrong kind or urgency");

		public final String label;

		Reason(String label) {
			this.label = label;
		}
	}

	/**
	 * A settings change offered to the member, and its exact reverse (DEV-15) as data, stored when applied so Undo works
	 * later, even after a restart: {@code kind} plus what it needs.
	 */
	public record Suggestion(String description, Runnable change, Map<String, Object> undo) {
	}

	static final int MAX_PER_MINUTE = 30;

	private final JdbcClient jdbc;
	private final ProfileService profiles;
	private final EnrollmentService enrollments;
	private final JournalReader journal;
	private final AuditLog audit;
	private final Map<Long, Deque<Instant>> recent = new ConcurrentHashMap<>();
	private final tools.jackson.databind.json.JsonMapper json = tools.jackson.databind.json.JsonMapper.builder().build();

	FeedbackService(JdbcClient jdbc, ProfileService profiles, EnrollmentService enrollments, JournalReader journal, AuditLog audit) {
		this.jdbc = jdbc;
		this.profiles = profiles;
		this.enrollments = enrollments;
		this.journal = journal;
		this.audit = audit;
	}

	@Transactional
	public void record(DecisionView d, boolean useful, Reason reason) {
		rateLimit(d.userId());
		jdbc.sql("""
				insert into feedback (decision_id, guild_id, user_id, verdict, reason) values (?, ?, ?, ?, ?)
				on conflict (decision_id) do update set verdict = excluded.verdict, reason = excluded.reason, updated_at = now()""")
				.params(d.decisionId(), d.guildId(), d.userId(), useful ? "USEFUL" : "NOT_USEFUL", reason == null ? null : reason.name())
				.update();
	}

	/** What to offer after a "Not useful" reason. */
	public Optional<Suggestion> suggest(DecisionView d, Reason reason) {
		Optional<Enrollment> e = enrollments.find(d.guildId(), d.userId());
		if (e.isEmpty() || e.get().status() == Enrollment.Status.LEFT) {
			return Optional.empty();
		}
		Profile p = profiles.profile(d.guildId(), d.userId());
		DecisionView named = safe(d);                                        // DEV-04: a shared alert never suggests a hidden keyword
		List<String> topics = named.details("TOPIC");
		List<String> keywords = named.details("KEYWORD");
		List<String> types = named.details("EVENT_TYPE");
		boolean highChannel = named.has("CHANNEL_HIGH");
		return switch (reason) {
			case ALREADY_KNEW, WRONG_CLASSIFICATION -> Optional.empty();
			case TOO_FREQUENT -> e.get().hourlyCap() > 1
					? Optional.of(new Suggestion("Lower your limit from %d to %d notifications per hour".formatted(e.get().hourlyCap(),
							Math.max(1, e.get().hourlyCap() / 2)), () -> enrollments.setHourlyCap(d.guildId(), d.userId(), Math.max(1, e.get().hourlyCap() / 2)),
							Map.of("kind", "LOWER_CAP", "previous", e.get().hourlyCap())))
					: Optional.empty();
			case NOT_IMPORTANT -> highChannel ? stopImportantChannel(d, p)
					: !types.isEmpty() ? stopFollowing(d, p, types.get(0)) : !topics.isEmpty() ? mute(d, p, topics.get(0)) : Optional.empty();
			case NOT_RELEVANT, WRONG_TOPIC -> !topics.isEmpty() ? mute(d, p, topics.get(0))
					: !keywords.isEmpty() ? unwatch(d, p, keywords.get(0))
					: !types.isEmpty() ? stopFollowing(d, p, types.get(0))
					: highChannel ? stopImportantChannel(d, p) : Optional.empty();
		};
	}

	/** Applies the suggestion for this reason (recomputed, never taken from the button) and records it. */
	@Transactional
	public Optional<String> apply(DecisionView d, Reason reason) {
		Optional<Suggestion> s = suggest(d, reason);
		s.ifPresent(x -> {
			x.change().run();
			jdbc.sql("update feedback set suggestion_applied = true, undo = ?::jsonb, updated_at = now() where decision_id = ?")
					.params(json.writeValueAsString(x.undo()), d.decisionId()).update();
			audit.record(d.guildId(), d.userId(), "FEEDBACK_SUGGESTION_APPLIED", Map.of("reason", reason.name()));
		});
		return s.map(Suggestion::description);
	}

	private static DecisionView safe(DecisionView d) {
		return new DecisionView(d.decisionId(), d.eventId(), d.guildId(), d.userId(), d.outcome(), d.score(), d.components(),
				app.attention.candidates.SharedAlerts.safeReasons(d.reasons()), d.policyVersion(), d.modelVersion(), d.createdAt());
	}

	private Optional<Suggestion> mute(DecisionView d, Profile p, String topic) {
		Set<String> watch = new LinkedHashSet<>(p.topics());
		watch.remove(topic);
		Set<String> mute = new LinkedHashSet<>(p.mutedTopics());
		mute.add(topic);
		return Optional.of(new Suggestion("Mute the topic **" + topic + "**", () -> profiles.setTopics(d.guildId(), d.userId(), watch, mute),
				Map.of("kind", "MUTE_TOPIC", "topic", topic, "watched", p.topics().contains(topic))));
	}

	private Optional<Suggestion> unwatch(DecisionView d, Profile p, String keyword) {
		List<String> watch = new ArrayList<>(p.keywords());
		watch.remove(keyword);
		return Optional.of(new Suggestion("Stop watching the keyword **" + keyword + "**",
				() -> profiles.setKeywords(d.guildId(), d.userId(), watch, p.alwaysKeywords()), Map.of("kind", "UNWATCH_KEYWORD", "keyword", keyword)));
	}

	private Optional<Suggestion> stopFollowing(DecisionView d, Profile p, String type) {
		Set<String> types = new LinkedHashSet<>(p.eventTypes());
		types.remove(type);
		return Optional.of(new Suggestion("Stop following **" + EventTypes.LABELS.getOrDefault(type, type) + "**",
				() -> profiles.setEventTypes(d.guildId(), d.userId(), types), Map.of("kind", "UNFOLLOW_KIND", "type", type)));
	}

	private Optional<Suggestion> stopImportantChannel(DecisionView d, Profile p) {
		long channel = journal.find(d.eventId()).map(m -> m.channelId()).orElse(-1L);
		if (p.channels().get(channel) != Profile.ChannelLevel.HIGH) {
			return Optional.empty();
		}
		List<ChannelChoice> high = new ArrayList<>(), ignore = new ArrayList<>();
		p.channels().forEach((id, level) -> (level == Profile.ChannelLevel.HIGH ? high : ignore).add(new ChannelChoice(id, "<#" + id + ">", true)));
		high.removeIf(c -> c.id() == channel);
		return Optional.of(new Suggestion("Stop treating <#" + channel + "> as important",
				() -> profiles.setChannels(d.guildId(), d.userId(), high, ignore), Map.of("kind", "UNIMPORTANT_CHANNEL", "channel", channel)));
	}

	/**
	 * DEV-15: reverse the suggestion applied for this decision — only that change, on the member's current settings, so
	 * anything they changed since is kept. Empty when there is nothing to undo.
	 */
	@Transactional
	public Optional<String> undo(DecisionView d) {
		Optional<String> stored = jdbc.sql("select undo::text from feedback where decision_id = ? and user_id = ? and suggestion_applied and undo is not null")
				.params(d.decisionId(), d.userId()).query(String.class).optional();
		if (stored.isEmpty()) {
			return Optional.empty();
		}
		tools.jackson.databind.JsonNode u = json.readTree(stored.get());
		Profile p = profiles.profile(d.guildId(), d.userId());
		String done = switch (u.get("kind").asString()) {
			case "MUTE_TOPIC" -> {
				String t = u.get("topic").asString();
				Set<String> mute = new LinkedHashSet<>(p.mutedTopics());
				mute.remove(t);
				Set<String> watch = new LinkedHashSet<>(p.topics());
				if (u.get("watched").asBoolean()) {
					watch.add(t);
				}
				profiles.setTopics(d.guildId(), d.userId(), watch, mute);
				yield "Unmuted the topic **" + t + "**" + (u.get("watched").asBoolean() ? " and watch it again" : "");
			}
			case "UNWATCH_KEYWORD" -> {
				String k = u.get("keyword").asString();
				List<String> watch = new ArrayList<>(p.keywords());
				if (!watch.contains(k)) {
					watch.add(k);
				}
				profiles.setKeywords(d.guildId(), d.userId(), watch, p.alwaysKeywords());
				yield "Watching the keyword **" + k + "** again";
			}
			case "UNFOLLOW_KIND" -> {
				String t = u.get("type").asString();
				Set<String> types = new LinkedHashSet<>(p.eventTypes());
				types.add(t);
				profiles.setEventTypes(d.guildId(), d.userId(), types);
				yield "Following **" + EventTypes.LABELS.getOrDefault(t, t) + "** again";
			}
			case "UNIMPORTANT_CHANNEL" -> {
				long channel = u.get("channel").asLong();
				List<ChannelChoice> high = new ArrayList<>(), ignore = new ArrayList<>();
				p.channels().forEach((id, level) -> (level == Profile.ChannelLevel.HIGH ? high : ignore).add(new ChannelChoice(id, "<#" + id + ">", true)));
				if (high.stream().noneMatch(c -> c.id() == channel) && ignore.stream().noneMatch(c -> c.id() == channel)) {
					high.add(new ChannelChoice(channel, "<#" + channel + ">", true));
				}
				profiles.setChannels(d.guildId(), d.userId(), high, ignore);
				yield "<#" + channel + "> is important to you again";
			}
			case "LOWER_CAP" -> {
				int previous = u.get("previous").asInt();
				enrollments.setHourlyCap(d.guildId(), d.userId(), previous);
				yield "Your limit is back to " + previous + " notifications per hour";
			}
			default -> throw new IllegalStateException("unknown undo " + u.get("kind"));
		};
		jdbc.sql("update feedback set suggestion_applied = false, undo = null, updated_at = now() where decision_id = ?").param(d.decisionId()).update();
		audit.record(d.guildId(), d.userId(), "FEEDBACK_SUGGESTION_UNDONE", Map.of("kind", u.get("kind").asString()));
		return Optional.of(done);
	}

	/** The per-member feedback limit is kept in memory; tests reset it. */
	public void clearRateLimits() {
		recent.clear();
	}

	private void rateLimit(long userId) {
		Instant now = Instant.now();
		Deque<Instant> q = recent.computeIfAbsent(userId, k -> new ConcurrentLinkedDeque<>());
		while (!q.isEmpty() && q.peekFirst().isBefore(now.minusSeconds(60))) {
			q.pollFirst();
		}
		if (q.size() >= MAX_PER_MINUTE) {
			throw new UserError("That's a lot of feedback at once — please wait a minute.");
		}
		q.addLast(now);
	}

	/** Aggregate counts for threshold tuning (no member ids, no content). */
	public Map<String, Long> counts(long guildId) {
		Map<String, Long> out = new java.util.TreeMap<>();
		jdbc.sql("select verdict || coalesce(':' || reason, ''), count(*) from feedback where guild_id = ? group by 1").param(guildId)
				.query(rs -> {
					out.put(rs.getString(1), rs.getLong(2));
				});
		return out;
	}

}
