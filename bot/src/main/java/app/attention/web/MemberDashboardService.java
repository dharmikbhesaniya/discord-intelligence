package app.attention.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import app.attention.inbox.FeedbackService;
import app.attention.inbox.InboxService;
import app.attention.profile.CustomRule;
import app.attention.profile.EventTypes;
import app.attention.profile.Keywords;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import app.attention.profile.TopicCatalog;
import app.attention.rules.RuleDraftService;
import app.attention.web.DashboardDtos.*;
import app.attention.web.DiscordDirectory.ChannelInfo;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;
import app.attention.web.WebSessionService.WebSession;
import org.springframework.stereotype.Service;

/** Handles member-scoped dashboard operations (opt-in, profile rules, schedule, inbox, feedback). */
@Service
class MemberDashboardService {

	static final String CONSENT_NOTICE = """
			Attention Bot only processes messages in channels permitted by this server's admins and visible to you.
			Notifications use only the topics, keywords, channels, message kinds, and rules you configure here.
			Message text is encrypted briefly to evaluate relevance and urgency, then automatically deleted.
			You can pause notifications or delete all your stored data in this server at any time.""";

	private final WebAccessGuard guard;
	private final GuildService guilds;
	private final OptedInCounter optedInCounter;
	private final EnrollmentService enrollments;
	private final ProfileService profiles;
	private final TopicCatalog topics;
	private final RuleDraftService ruleDrafts;
	private final InboxService inbox;
	private final FeedbackService feedback;
	private final DecisionQueries decisions;
	private final DiscordDirectory directory;
	private final DiscordOAuthService oauth;

	private final app.attention.enrollment.MemberPreferences preferences;
	private final app.attention.inbox.FollowUpService followUpService;
	private final app.attention.inbox.ReminderService reminders;
	private final app.attention.inbox.SavedItems savedItems;

	MemberDashboardService(WebAccessGuard guard, GuildService guilds, OptedInCounter optedInCounter,
			EnrollmentService enrollments, ProfileService profiles, TopicCatalog topics, RuleDraftService ruleDrafts,
			InboxService inbox, FeedbackService feedback, DecisionQueries decisions,
			DiscordDirectory directory, DiscordOAuthService oauth, app.attention.enrollment.MemberPreferences preferences,
			app.attention.inbox.FollowUpService followUpService, app.attention.inbox.ReminderService reminders,
			app.attention.inbox.SavedItems savedItems) {
		this.savedItems = savedItems;
		this.reminders = reminders;
		this.preferences = preferences;
		this.followUpService = followUpService;
		this.guard = guard;
		this.guilds = guilds;
		this.optedInCounter = optedInCounter;
		this.enrollments = enrollments;
		this.profiles = profiles;
		this.topics = topics;
		this.ruleDrafts = ruleDrafts;
		this.inbox = inbox;
		this.feedback = feedback;
		this.decisions = decisions;
		this.directory = directory;
		this.oauth = oauth;
	}

	ServerListResponse listServers(WebSession session) {
		List<ActiveServerSummary> active = new ArrayList<>();
		Set<Long> activeIds = new LinkedHashSet<>();
		// Discord sign-in tells us which servers the person is in; looking them up in every other server the bot is in
		// would cost one Discord API call each. Without that list (dev sign-in, or after a restart) check them all.
		Set<Long> theirServers = new java.util.HashSet<>();
		session.oauthGuilds().forEach(g -> theirServers.add(g.guildId()));
		for (GuildPolicy p : guilds.activePolicies()) {
			long gid = p.guildId();
			activeIds.add(gid);
			if (!theirServers.isEmpty() && !theirServers.contains(gid)) {
				continue;
			}
			var memberOpt = directory.member(gid, session.userId());
			if (memberOpt.isEmpty()) {
				continue;
			}
			MemberSnapshot member = memberOpt.get();
			GuildSnapshot snap = directory.guild(gid).orElse(null);
			String name = snap != null ? snap.name() : guilds.name(gid).orElse("Server " + gid);
			String icon = snap != null ? snap.iconUrl() : null;
			String status = enrollments.find(gid, session.userId()).map(e -> e.status().name()).orElse("NOT_ENROLLED");
			active.add(new ActiveServerSummary(String.valueOf(gid), name, icon, p.intelligenceEnabled(),
					member.canManageServer(), optedInCounter.countOptedIn(gid), status));
		}
		List<InvitableServerSummary> invitable = session.oauthGuilds().stream()
				.filter(g -> g.canManage() && !activeIds.contains(g.guildId()))
				.map(g -> new InvitableServerSummary(String.valueOf(g.guildId()), g.name(), g.iconUrl(),
						oauth.botInviteUrl(g.guildId())))
				.toList();
		return new ServerListResponse(active, invitable, oauth.botInviteUrl(null));
	}

	MemberWorkspaceResponse workspace(WebSession session, long guildId) {
		GuildPolicy policy = guard.requireActivePolicy(guildId);
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		String guildName = snap != null ? snap.name() : guilds.name(guildId).orElse("Server " + guildId);
		String iconUrl = snap != null ? snap.iconUrl() : null;

		Enrollment enrollment = enrollments.find(guildId, session.userId())
				.filter(e -> e.status() != Enrollment.Status.LEFT)
				.orElse(null);
		Profile profile = enrollment == null ? Profile.empty() : profiles.profile(guildId, session.userId());
		List<ChannelDto> visible = snap == null ? List.of() : snap.channels().stream()
				.filter(c -> member.visibleChannelIds().contains(c.id()))
				.map(c -> new ChannelDto(String.valueOf(c.id()), c.name(), c.type(), c.isPrivate(), c.botHasAccess()))
				.toList();

		List<ServerTopicDto> serverTopics = new ArrayList<>();
		topics.serverTopics(guildId).forEach((id, terms) -> serverTopics.add(new ServerTopicDto(id, terms)));

		return new MemberWorkspaceResponse(
				String.valueOf(guildId), guildName, iconUrl, policy.intelligenceEnabled(), policy.allowDm(),
				directory.runtimeInfo().limitedMode(), member.canManageServer(), EnrollmentService.CONSENT_VERSION,
				CONSENT_NOTICE, toEnrollmentDto(enrollment), toProfileDto(profile), visible, topics.defaultIds(),
				serverTopics, eventTypeOptions(), deliveryModeOptions(), feedbackReasonOptions(),
				app.attention.profile.KindPresets.ALL.stream().map(p -> new KindPresetDto(p.key(), p.name(), p.words())).toList(),
				snoozed(guildId, session.userId()), temporaryDtos(guildId, session.userId()),
				app.attention.enrollment.SetupTemplates.ALL.stream().map(t -> new SetupTemplateDto(t.id(), t.name(), t.description(), t.topics(),
						t.eventTypes(), t.mode().name())).toList());
	}

	// ------------------------------------------------------------------ DEV-28: timing controls

	private Map<String, String> snoozed(long guildId, long userId) {
		Map<String, String> out = new java.util.LinkedHashMap<>();
		profiles.snoozes(guildId, userId).forEach((id, until) -> out.put(id.toString(), until.toString()));
		return out;
	}

	private List<TemporaryInterestDto> temporaryDtos(long guildId, long userId) {
		return profiles.temporary(guildId, userId).stream()
				.map(t -> new TemporaryInterestDto(t.id().toString(), t.type(), t.value(), t.until().toString())).toList();
	}

	/** @param req duration 1h, 1d, 1w, forever (until resumed) or resume */
	Map<String, String> snoozeRule(WebSession session, long guildId, String rawRuleId, SnoozeRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		java.util.UUID id = parseUuid(rawRuleId, "rule");
		String d = req == null || req.duration() == null ? "" : req.duration().strip();
		switch (d) {
			case "resume" -> profiles.resumeRule(guildId, session.userId(), id);
			case "1h" -> profiles.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofHours(1));
			case "1d" -> profiles.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofDays(1));
			case "1w" -> profiles.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofDays(7));
			case "forever" -> profiles.snoozeRule(guildId, session.userId(), id, null);
			default -> throw new UserError("Snooze for 1h, 1d or 1w, forever (until you resume it), or resume.");
		}
		return snoozed(guildId, session.userId());
	}

	List<TemporaryInterestDto> addTemporary(WebSession session, long guildId, TemporaryRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req == null) {
			throw new UserError("Say what to follow, and for how many days.");
		}
		profiles.addTemporary(guildId, session.userId(), req.type(), req.value(), req.days());
		return temporaryDtos(guildId, session.userId());
	}

	List<TemporaryInterestDto> removeTemporary(WebSession session, long guildId, String rawId) {
		guard.requireMember(guildId, session.userId());
		if (!profiles.removeTemporary(guildId, session.userId(), parseUuid(rawId, "interest"))) {
			throw new WebExceptions.NotFoundException("Not found.");
		}
		return temporaryDtos(guildId, session.userId());
	}

	/** @param req at: a local date and time ("2026-12-24T16:00") in the member's time zone for that server */
	String setReminder(WebSession session, long guildId, long messageId, ReminderRequest req) {
		guard.requireMember(guildId, session.userId());
		java.time.LocalDateTime at;
		try {
			at = java.time.LocalDateTime.parse(req == null || req.at() == null ? "" : req.at().strip());
		}
		catch (java.time.format.DateTimeParseException e) {
			throw new UserError("Pick a date and time.");
		}
		return reminders.set(session.userId(), guildId, messageId, at).toString();
	}

	void cancelReminder(WebSession session, long guildId, long messageId) {
		reminders.cancel(session.userId(), guildId, messageId);
	}

	EnrollmentDto optIn(WebSession session, long guildId, OptInRequest req) {
		guard.requireActivePolicy(guildId);
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		Set<String> pickedTopics = req.topics() == null ? Set.of() : new LinkedHashSet<>(req.topics());
		Set<String> pickedEvents = req.eventTypes() == null ? Set.of() : new LinkedHashSet<>(req.eventTypes());
		Enrollment saved = enrollments.optIn(guildId, session.userId(), member.isBot(), pickedTopics, pickedEvents,
				parseDeliveryMode(req.deliveryMode()));
		return toEnrollmentDto(saved);
	}

	EnrollmentDto pause(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		enrollments.pause(guildId, session.userId());
		return toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
	}

	EnrollmentDto resume(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		enrollments.resume(guildId, session.userId());
		return toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
	}

	int forget(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		return enrollments.forget(guildId, session.userId());
	}

	TopicSaveResponse saveTopics(WebSession session, long guildId, TopicsRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			Profile now = profiles.profile(guildId, session.userId());
			requireUnchanged(same(req.previous().topics(), now.topics()) && same(req.previous().mutedTopics(), now.mutedTopics()), "topics");
		}
		Set<String> watch = req.watch() == null ? Set.of() : new LinkedHashSet<>(req.watch());
		Set<String> mute = req.mute() == null ? Set.of() : new LinkedHashSet<>(req.mute());
		String warning = profiles.setTopics(guildId, session.userId(), watch, mute);
		Profile updated = profiles.profile(guildId, session.userId());
		return new TopicSaveResponse(warning, List.copyOf(updated.topics()), List.copyOf(updated.mutedTopics()));
	}

	ProfileDto saveKeywords(WebSession session, long guildId, KeywordsRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			Profile now = profiles.profile(guildId, session.userId());
			requireUnchanged(same(req.previous().keywords(), now.keywords()) && same(req.previous().alwaysKeywords(), now.alwaysKeywords()),
					"keywords");
		}
		profiles.setKeywords(guildId, session.userId(), Keywords.parse(req.watch()), Keywords.parse(req.always()));
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto saveChannels(WebSession session, long guildId, ChannelsRequest req) {
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			ProfileDto now = toProfileDto(profiles.profile(guildId, session.userId()));
			requireUnchanged(same(req.previous().highChannelIds(), now.highChannelIds())
					&& same(req.previous().ignoredChannelIds(), now.ignoredChannelIds()), "channel choices");
		}
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		profiles.setChannels(guildId, session.userId(),
				toChannelChoices(req.highChannelIds(), member, snap),
				toChannelChoices(req.ignoredChannelIds(), member, snap));
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto saveEvents(WebSession session, long guildId, EventsRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			ProfileDto now = toProfileDto(profiles.profile(guildId, session.userId()));
			requireUnchanged(same(req.previous().eventTypes(), now.eventTypes())
					&& same(following(req.previous()), following(now)), "message kinds");
		}
		profiles.setEventTypes(guildId, session.userId(),
				req.eventTypes() == null ? Set.of() : new LinkedHashSet<>(req.eventTypes()));
		if (req.customKindIds() != null) {
			Set<UUID> follow = new LinkedHashSet<>();
			req.customKindIds().forEach(raw -> follow.add(parseUuid(raw, "kind")));
			profiles.setFollowedCustomKinds(guildId, session.userId(), follow);
		}
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto addPresetKind(WebSession session, long guildId, String key) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		profiles.addPresetKind(guildId, session.userId(), key);
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto addCustomKind(WebSession session, long guildId, AddCustomKindRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		profiles.addCustomKind(guildId, session.userId(), req == null ? null : req.name(), req == null ? null : req.words());
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto removeCustomKind(WebSession session, long guildId, String rawKindId) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (!profiles.removeCustomKind(guildId, session.userId(), parseUuid(rawKindId, "kind"))) {
			throw new WebExceptions.NotFoundException("Kind not found.");
		}
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	private static UUID parseUuid(String raw, String what) {
		try {
			return UUID.fromString(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Invalid " + what + " id.");
		}
	}

	EnrollmentDto saveNotifications(WebSession session, long guildId, NotificationsRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			EnrollmentDto now = toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
			EnrollmentDto was = req.previous();
			requireUnchanged(now != null && java.util.Objects.equals(was.deliveryMode(), now.deliveryMode())
					&& java.util.Objects.equals(was.digestTime(), now.digestTime()) && java.util.Objects.equals(was.timezone(), now.timezone())
					&& java.util.Objects.equals(blank(was.quietStart()), now.quietStart()) && java.util.Objects.equals(blank(was.quietEnd()), now.quietEnd())
					&& was.hourlyCap() == now.hourlyCap()
					&& (was.skipNativePings() == null || was.skipNativePings().equals(now.skipNativePings())), "notification settings");
		}
		enrollments.setDeliveryMode(guildId, session.userId(), parseDeliveryMode(req.deliveryMode()));
		enrollments.setSchedule(guildId, session.userId(), req.digestTime(), req.quietHours(), req.timezone(), req.hourlyCap());
		if (req.skipNativePings() != null) {
			enrollments.setSkipNativePings(guildId, session.userId(), req.skipNativePings());
		}
		if (req.ageRestrictedOptIn() != null) {
			enrollments.setAgeRestrictedOptIn(guildId, session.userId(), req.ageRestrictedOptIn());
		}
		return toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
	}

	CustomRuleDto addRule(WebSession session, long guildId, CustomRuleRequest req) {
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		List<ChannelChoice> channels = toChannelChoices(req.channelIds(), member, snap);
		Set<Long> channelIds = new LinkedHashSet<>();
		channels.forEach(c -> channelIds.add(c.id()));
		CustomRule draft = new CustomRule(
				null, req.name(),
				req.phrases() == null ? List.of() : req.phrases(),
				req.allPhrases(),
				req.topics() == null ? Set.of() : new LinkedHashSet<>(req.topics()),
				req.eventTypes() == null ? Set.of() : new LinkedHashSet<>(req.eventTypes()),
				channelIds, parseRuleAction(req.action()));
		List<String> warnings = profiles.conflicts(guildId, session.userId(), draft, channelIds);           // DEV-14
		return toRuleDto(profiles.addRule(guildId, session.userId(), draft, channels), false, warnings);
	}

	CustomRuleDto proposeRule(WebSession session, long guildId, ProposeRuleRequest req) {
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		Map<String, Long> visibleByName = new HashMap<>();
		if (snap != null) {
			for (ChannelInfo ch : snap.channels()) {
				if (member.visibleChannelIds().contains(ch.id())) {
					visibleByName.put(ch.name().toLowerCase(Locale.ROOT), ch.id());
				}
			}
		}
		RuleDraftService.Draft drafted = ruleDrafts.draft(guildId, req.description(), visibleByName);
		CustomRule draft = drafted.rule();
		Set<Long> allowed = new LinkedHashSet<>();
		draft.channels().stream().filter(member.visibleChannelIds()::contains).forEach(allowed::add);
		CustomRule proposed = new CustomRule(null, draft.name(), draft.phrases(), draft.allPhrases(), draft.topics(), draft.eventTypes(),
				allowed, draft.action());
		return toRuleDto(proposed, drafted.byAi(), profiles.conflicts(guildId, session.userId(), proposed, allowed));   // DEV-14
	}

	void removeRule(WebSession session, long guildId, String rawRuleId) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		UUID ruleId;
		try {
			ruleId = UUID.fromString(rawRuleId);
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Invalid rule id.");
		}
		if (!profiles.removeRule(guildId, session.userId(), ruleId)) {
			throw new WebExceptions.NotFoundException("Rule not found.");
		}
	}

	InboxPageResponse inboxPage(WebSession session, long guildId, int page) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		int safePage = Math.max(0, page);
		List<InboxService.Item> items = inbox.page(guildId, session.userId(), safePage);
		boolean hasMore = !inbox.page(guildId, session.userId(), safePage + 1).isEmpty();
		Map<Long, String> names = WebAccessGuard.channelNames(directory.guild(guildId).orElse(null));
		List<InboxItemDto> dtos = items.stream().map(item -> toInboxItemDto(item, names)).toList();
		return new InboxPageResponse(safePage, hasMore, dtos);
	}

	private InboxItemDto toInboxItemDto(InboxService.Item item, Map<Long, String> names) {
		long cid = item.message().threadId() != null ? item.message().threadId() : item.message().channelId();
		String chName = names.getOrDefault(item.message().channelId(), String.valueOf(cid));
		return new InboxItemDto(
				item.decision().decisionId().toString(),
				item.decision().eventType(),
				item.decision().outcome(),
				item.decision().score().toPlainString(),
				item.message().text(),
				String.valueOf(cid),
				chName,
				item.message().jumpUrl(),
				item.decision().createdAt().toString(),
				inbox.explain(item.decision()),
				item.decision().reasons());
	}

	static final java.util.Set<String> OUTCOMES = java.util.Set.of("IMMEDIATE", "DIGEST", "INBOX");

	/**
	 * DEV-25: the member's inbox across every server they opted in to, newest first. A server is included only while the
	 * bot is installed there and the member is still in it (checked with Discord, as for the per-server pages).
	 */
	EverywhereResponse everywhere(WebSession session, String server, String kind, String outcome, int days, int page, String q,
			String topic, boolean savedOnly) {
		long user = session.userId();
		Long guildFilter = server == null || server.isBlank() ? null : WebAccessGuard.parseSnowflake(server, "Server");
		String kindFilter = kind == null || kind.isBlank() ? null : kind.strip();
		if (kindFilter != null && !app.attention.profile.EventTypes.LABELS.containsKey(kindFilter)) {
			throw new UserError("Unknown kind of message: " + kindFilter);
		}
		String outcomeFilter = outcome == null || outcome.isBlank() ? null : outcome.strip();
		if (outcomeFilter != null && !OUTCOMES.contains(outcomeFilter)) {
			throw new UserError("Outcome must be IMMEDIATE, DIGEST or INBOX.");
		}
		Map<Long, Boolean> member = new java.util.HashMap<>();
		java.util.function.LongPredicate stillMember = g -> member.computeIfAbsent(g, x -> directory.member(x, user).isPresent());
		var result = inbox.everywhere(user, stillMember,
				new InboxService.Filter(guildFilter, kindFilter, outcomeFilter, days).withSearch(q, topic, savedOnly), page);
		java.util.Set<String> savedKeys = savedItems.keys(user);
		Map<Long, Map<Long, String>> channels = new java.util.HashMap<>();
		List<EverywhereItemDto> items = result.items().stream().map(i -> {
			long g = i.decision().guildId();
			var names = channels.computeIfAbsent(g, x -> WebAccessGuard.channelNames(directory.guild(x).orElse(null)));
			return new EverywhereItemDto(String.valueOf(g), serverName(g), String.valueOf(i.message().messageId()), toInboxItemDto(i, names),
					savedKeys.contains(g + ":" + i.message().messageId()));
		}).toList();
		List<UnavailableServerDto> unavailable = unavailableDtos(result.unavailable());
		java.util.Set<Long> gone = new java.util.HashSet<>();
		result.unavailable().forEach(u -> gone.add(u.guildId()));
		List<ServerOptionDto> servers = enrollments.allFor(user).stream()
				.filter(e -> e.status() != Enrollment.Status.LEFT && !gone.contains(e.guildId()) && guilds.activePolicy(e.guildId()).isPresent()
						&& stillMember.test(e.guildId()))
				.map(e -> new ServerOptionDto(String.valueOf(e.guildId()), serverName(e.guildId()))).toList();
		return new EverywhereResponse(Math.max(0, page), result.hasMore(), items, unavailable, servers, eventTypeOptions(),
				preferences.combineDigests(user));
	}

	/** DEV-26: the member's follow-ups and incident timelines, from the servers they can use now. */
	FollowUpsResponse followUps(WebSession session, boolean includeClosed) {
		long user = session.userId();
		Map<Long, Boolean> member = new java.util.HashMap<>();
		java.util.function.LongPredicate stillMember = g -> member.computeIfAbsent(g, x -> directory.member(x, user).isPresent());
		var result = followUpService.followUps(user, stillMember, includeClosed);
		Map<String, String> reminderAt = new java.util.HashMap<>();
		reminders.pending(user).forEach(r -> reminderAt.put(r.guildId() + ":" + r.messageId(), r.at().toString()));
		Map<Long, Map<Long, String>> channels = new java.util.HashMap<>();
		java.util.function.Function<app.attention.events.JournaledMessage, String> channelName = m -> {
			var names = channels.computeIfAbsent(m.guildId(), x -> WebAccessGuard.channelNames(directory.guild(x).orElse(null)));
			long cid = m.threadId() != null ? m.threadId() : m.channelId();
			return names.getOrDefault(m.channelId(), String.valueOf(cid));
		};
		List<FollowUpDto> items = result.items().stream().map(f -> new FollowUpDto(String.valueOf(f.guildId()), serverName(f.guildId()),
				String.valueOf(f.message().messageId()), f.decision().eventType(), f.kinds(), f.evidence(), f.state(), f.message().text(),
				channelName.apply(f.message()), f.message().jumpUrl(), f.decision().createdAt().toString(),
				reminderAt.get(f.guildId() + ":" + f.message().messageId()))).toList();
		List<TimelineDto> incidents = result.incidents().stream().map(t -> new TimelineDto(String.valueOf(t.guildId()), serverName(t.guildId()),
				t.eventType(), t.state(), t.confirmedBy(), t.entries().stream().map(e -> new TimelineEntryDto(e.label(), e.message().text(),
						channelName.apply(e.message()), e.message().jumpUrl(), String.valueOf(e.message().createdAt()))).toList())).toList();
		return new FollowUpsResponse(items, incidents, unavailableDtos(result.unavailable()));
	}

	void setFollowUpState(WebSession session, long guildId, long messageId, FollowUpStateRequest req) {
		followUpService.setState(session.userId(), guildId, messageId, req == null ? null : req.state());
	}

	private List<UnavailableServerDto> unavailableDtos(List<InboxService.Unavailable> list) {
		return list.stream().map(u -> new UnavailableServerDto(String.valueOf(u.guildId()), serverName(u.guildId()), u.reason(),
				switch (u.reason()) {
					case "LEFT" -> "You left this server, so its items aren't shown.";
					case "BOT_REMOVED" -> "The bot was removed from this server, so its items aren't available.";
					default -> "You're no longer a member of this server, so its items aren't shown.";
				})).toList();
	}

	/** DEV-29: save or unsave one of the member's inbox items (a reference only). */
	void saveItem(WebSession session, long guildId, long messageId, boolean save) {
		if (save) {
			savedItems.save(session.userId(), guildId, messageId);
		}
		else {
			savedItems.unsave(session.userId(), guildId, messageId);
		}
	}

	PreferencesDto savePreferences(WebSession session, PreferencesRequest req) {
		if (req == null || req.combineDigests() == null) {
			throw new UserError("Say whether to combine your digests.");
		}
		preferences.setCombineDigests(session.userId(), req.combineDigests());
		return new PreferencesDto(preferences.combineDigests(session.userId()));
	}

	private String serverName(long guildId) {
		return directory.guild(guildId).map(GuildSnapshot::name).or(() -> guilds.name(guildId)).orElse("Server " + guildId);
	}

	FeedbackResultDto submitFeedback(WebSession session, long guildId, String rawDecisionId, FeedbackRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		DecisionView decision = requireOwnedDecision(guildId, session.userId(), rawDecisionId);
		FeedbackService.Reason reason = req.useful() ? null : parseFeedbackReason(req.reason());
		feedback.record(decision, req.useful(), reason);
		if (req.useful() || reason == null) {
			return new FeedbackResultDto(null, null);
		}
		String suggestion = feedback.suggest(decision, reason).map(FeedbackService.Suggestion::description).orElse(null);
		return new FeedbackResultDto(suggestion, reason.name());
	}

	String applyFeedbackSuggestion(WebSession session, long guildId, String rawDecisionId, ApplyFeedbackRequest req) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		DecisionView decision = requireOwnedDecision(guildId, session.userId(), rawDecisionId);
		return feedback.apply(decision, parseFeedbackReason(req.reason())).orElse("No setting change was needed.");
	}

	/** DEV-15: take back the suggestion applied for this notification. */
	String undoFeedbackSuggestion(WebSession session, long guildId, String rawDecisionId) {
		guard.requireMember(guildId, session.userId());
		enrollments.requireEnrolled(guildId, session.userId());
		DecisionView decision = requireOwnedDecision(guildId, session.userId(), rawDecisionId);
		return feedback.undo(decision).map(u -> "Undone: " + u + ".").orElse("Nothing to undo.");
	}

	private DecisionView requireOwnedDecision(long guildId, long userId, String rawDecisionId) {
		UUID decisionId;
		try {
			decisionId = UUID.fromString(rawDecisionId);
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Invalid decision id.");
		}
		return decisions.byId(decisionId)
				.filter(d -> d.guildId() == guildId && d.userId() == userId)
				.filter(inbox::explainable)
				.orElseThrow(() -> new WebExceptions.NotFoundException("Notification item not found."));
	}

	private static List<ChannelChoice> toChannelChoices(List<String> rawIds, MemberSnapshot member, GuildSnapshot snap) {
		if (rawIds == null || rawIds.isEmpty()) {
			return List.of();
		}
		Map<Long, String> names = WebAccessGuard.channelNames(snap);
		List<ChannelChoice> out = new ArrayList<>();
		for (String raw : rawIds) {
			long cid = WebAccessGuard.parseSnowflake(raw, "Channel");
			boolean visible = member.visibleChannelIds().contains(cid);
			out.add(new ChannelChoice(cid, names.containsKey(cid) ? "#" + names.get(cid) : "<#" + cid + ">", visible));
		}
		return out;
	}

	/**
	 * DEV-24 (R-UI-09): the page saves a whole section; if that section changed since the page loaded it (in Discord or another
	 * tab), saving would silently undo that change, so it is refused (409) and the page reloads.
	 */
	private static void requireUnchanged(boolean unchanged, String what) {
		if (!unchanged) {
			throw new UserError("Your " + what + " were changed by someone else since this page loaded (in Discord or another tab). "
					+ "Nothing was saved; the page now shows the current settings.");
		}
	}

	private static boolean same(java.util.Collection<String> seen, java.util.Collection<String> now) {
		return new java.util.HashSet<>(seen == null ? List.of() : seen).equals(new java.util.HashSet<>(now == null ? List.of() : now));
	}

	private static List<String> following(ProfileDto p) {
		return p.customKinds() == null ? List.of() : p.customKinds().stream().filter(CustomKindDto::following).map(CustomKindDto::id).toList();
	}

	private static String blank(String s) {
		return s == null ? "" : s;
	}

	private static EnrollmentDto toEnrollmentDto(Enrollment e) {
		if (e == null) {
			return null;
		}
		return new EnrollmentDto(e.status().name(), e.consentVersion(), e.deliveryMode().name(),
				e.digestTime().toString(), e.timezone(),
				e.quietStart() == null ? "" : e.quietStart().toString(),
				e.quietEnd() == null ? "" : e.quietEnd().toString(),
				e.hourlyCap(), e.dmAvailable(), e.skipNativePings(), e.ageRestrictedOptIn());
	}

	private static ProfileDto toProfileDto(Profile p) {
		List<String> high = new ArrayList<>();
		List<String> ignored = new ArrayList<>();
		p.channels().forEach((id, level) -> (level == Profile.ChannelLevel.HIGH ? high : ignored).add(String.valueOf(id)));
		return new ProfileDto(List.copyOf(p.topics()), List.copyOf(p.mutedTopics()), List.copyOf(p.keywords()),
				List.copyOf(p.alwaysKeywords()), high, ignored, List.copyOf(p.eventTypes()),
				p.rules().stream().map(MemberDashboardService::toRuleDto).toList(),
				p.customKinds().stream().map(k -> new CustomKindDto(k.id().toString(), k.name(), k.phrases(), k.following())).toList());
	}

	private static CustomRuleDto toRuleDto(CustomRule r) {
		return toRuleDto(r, false);
	}

	private static CustomRuleDto toRuleDto(CustomRule r, boolean aiDrafted) {
		return toRuleDto(r, aiDrafted, List.of());
	}

	private static CustomRuleDto toRuleDto(CustomRule r, boolean aiDrafted, List<String> warnings) {
		return new CustomRuleDto(r.id() == null ? null : r.id().toString(), r.name(), r.phrases(), r.allPhrases(),
				List.copyOf(r.topics()), List.copyOf(r.eventTypes()),
				r.channels().stream().map(String::valueOf).sorted().toList(), r.action().name(), r.describe(), aiDrafted, warnings);
	}

	private static List<OptionDto> eventTypeOptions() {
		return EventTypes.LABELS.entrySet().stream().map(e -> new OptionDto(e.getKey(), e.getValue(), "")).toList();
	}

	private static List<OptionDto> deliveryModeOptions() {
		return Arrays.stream(Enrollment.DeliveryMode.values()).map(m -> {
			int idx = m.label.indexOf('—');
			String title = idx > 0 ? m.label.substring(0, idx).strip() : m.name();
			String desc = idx > 0 ? m.label.substring(idx + 1).strip() : m.label;
			return new OptionDto(m.name(), title, desc);
		}).toList();
	}

	private static List<OptionDto> feedbackReasonOptions() {
		return Arrays.stream(FeedbackService.Reason.values())
				.map(r -> new OptionDto(r.name(), r.label, ""))
				.toList();
	}

	private static Enrollment.DeliveryMode parseDeliveryMode(String raw) {
		try {
			return Enrollment.DeliveryMode.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid delivery mode.");
		}
	}

	private static CustomRule.Action parseRuleAction(String raw) {
		try {
			return CustomRule.Action.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid rule action (NOTIFY, IMPORTANT, or NEVER).");
		}
	}

	private static FeedbackService.Reason parseFeedbackReason(String raw) {
		try {
			return FeedbackService.Reason.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid feedback reason.");
		}
	}
}
