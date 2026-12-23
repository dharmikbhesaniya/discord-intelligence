package app.attention.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import app.attention.inbox.FeedbackService;
import app.attention.inbox.InboxService;
import app.attention.profile.EventTypes;
import app.attention.web.DashboardDtos.*;
import app.attention.web.WebSessionService.WebSession;
import org.springframework.stereotype.Service;

import static app.attention.web.MemberViews.*;

/** Member inbox pages on the web dashboard: per-server and all-servers inbox, saved items, follow-ups, reminders and feedback. */
@Service
class MemberInboxService {

	private final MemberChecks checks;
	private final WebAccessGuard guard;
	private final GuildService guilds;
	private final EnrollmentService enrollments;
	private final InboxService inbox;
	private final FeedbackService feedback;
	private final DecisionQueries decisions;
	private final DiscordDirectory directory;
	private final app.attention.enrollment.MemberPreferences preferences;
	private final app.attention.inbox.FollowUpService followUpService;
	private final app.attention.inbox.ReminderService reminders;
	private final app.attention.inbox.SavedItems savedItems;

	MemberInboxService(MemberChecks checks, WebAccessGuard guard, GuildService guilds, EnrollmentService enrollments, InboxService inbox,
			FeedbackService feedback, DecisionQueries decisions, DiscordDirectory directory, app.attention.enrollment.MemberPreferences preferences,
			app.attention.inbox.FollowUpService followUpService, app.attention.inbox.ReminderService reminders,
			app.attention.inbox.SavedItems savedItems) {
		this.checks = checks;
		this.guard = guard;
		this.guilds = guilds;
		this.enrollments = enrollments;
		this.inbox = inbox;
		this.feedback = feedback;
		this.decisions = decisions;
		this.directory = directory;
		this.preferences = preferences;
		this.followUpService = followUpService;
		this.reminders = reminders;
		this.savedItems = savedItems;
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

	InboxPageResponse inboxPage(WebSession session, long guildId, int page) {
		checks.requireMemberEnrolled(guildId, session.userId());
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
			return new EverywhereItemDto(String.valueOf(g), checks.serverName(g), String.valueOf(i.message().messageId()), toInboxItemDto(i, names),
					savedKeys.contains(g + ":" + i.message().messageId()));
		}).toList();
		List<UnavailableServerDto> unavailable = unavailableDtos(result.unavailable());
		java.util.Set<Long> gone = new java.util.HashSet<>();
		result.unavailable().forEach(u -> gone.add(u.guildId()));
		List<ServerOptionDto> servers = enrollments.allFor(user).stream()
				.filter(e -> e.status() != Enrollment.Status.LEFT && !gone.contains(e.guildId()) && guilds.activePolicy(e.guildId()).isPresent()
						&& stillMember.test(e.guildId()))
				.map(e -> new ServerOptionDto(String.valueOf(e.guildId()), checks.serverName(e.guildId()))).toList();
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
		List<FollowUpDto> items = result.items().stream().map(f -> new FollowUpDto(String.valueOf(f.guildId()), checks.serverName(f.guildId()),
				String.valueOf(f.message().messageId()), f.decision().eventType(), f.kinds(), f.evidence(), f.state(), f.message().text(),
				channelName.apply(f.message()), f.message().jumpUrl(), f.decision().createdAt().toString(),
				reminderAt.get(f.guildId() + ":" + f.message().messageId()))).toList();
		List<TimelineDto> incidents = result.incidents().stream().map(t -> new TimelineDto(String.valueOf(t.guildId()), checks.serverName(t.guildId()),
				t.eventType(), t.state(), t.confirmedBy(), t.entries().stream().map(e -> new TimelineEntryDto(e.label(), e.message().text(),
						channelName.apply(e.message()), e.message().jumpUrl(), String.valueOf(e.message().createdAt()))).toList())).toList();
		return new FollowUpsResponse(items, incidents, unavailableDtos(result.unavailable()));
	}

	void setFollowUpState(WebSession session, long guildId, long messageId, FollowUpStateRequest req) {
		followUpService.setState(session.userId(), guildId, messageId, req == null ? null : req.state());
	}

	private List<UnavailableServerDto> unavailableDtos(List<InboxService.Unavailable> list) {
		return list.stream().map(u -> new UnavailableServerDto(String.valueOf(u.guildId()), checks.serverName(u.guildId()), u.reason(),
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

	FeedbackResultDto submitFeedback(WebSession session, long guildId, String rawDecisionId, FeedbackRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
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
		checks.requireMemberEnrolled(guildId, session.userId());
		DecisionView decision = requireOwnedDecision(guildId, session.userId(), rawDecisionId);
		return feedback.apply(decision, parseFeedbackReason(req.reason())).orElse("No setting change was needed.");
	}

	/** DEV-15: take back the suggestion applied for this notification. */
	String undoFeedbackSuggestion(WebSession session, long guildId, String rawDecisionId) {
		checks.requireMemberEnrolled(guildId, session.userId());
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
}
