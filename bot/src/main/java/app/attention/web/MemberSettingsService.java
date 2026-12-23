package app.attention.web;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.profile.CustomRule;
import app.attention.profile.Keywords;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import app.attention.rules.RuleDraftService;
import app.attention.web.DashboardDtos.*;
import app.attention.web.DiscordDirectory.ChannelInfo;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;
import app.attention.web.WebSessionService.WebSession;
import org.springframework.stereotype.Service;

import static app.attention.web.MemberViews.*;

/** Member settings on the web dashboard: topics, keywords, channels, kinds, notifications, rules, snoozes and temporary interests. */
@Service
class MemberSettingsService {

	private final MemberChecks checks;
	private final WebAccessGuard guard;
	private final EnrollmentService enrollments;
	private final ProfileService profiles;
	private final app.attention.profile.ProfileTimingService timing;
	private final RuleDraftService ruleDrafts;
	private final DiscordDirectory directory;

	MemberSettingsService(MemberChecks checks, WebAccessGuard guard, EnrollmentService enrollments, ProfileService profiles,
			app.attention.profile.ProfileTimingService timing, RuleDraftService ruleDrafts, DiscordDirectory directory) {
		this.checks = checks;
		this.guard = guard;
		this.enrollments = enrollments;
		this.profiles = profiles;
		this.timing = timing;
		this.ruleDrafts = ruleDrafts;
		this.directory = directory;
	}

	// ------------------------------------------------------------------ DEV-28: timing controls

	Map<String, String> snoozed(long guildId, long userId) {
		Map<String, String> out = new java.util.LinkedHashMap<>();
		timing.snoozes(guildId, userId).forEach((id, until) -> out.put(id.toString(), until.toString()));
		return out;
	}

	List<TemporaryInterestDto> temporaryDtos(long guildId, long userId) {
		return timing.temporary(guildId, userId).stream()
				.map(t -> new TemporaryInterestDto(t.id().toString(), t.type(), t.value(), t.until().toString())).toList();
	}

	/** @param req duration 1h, 1d, 1w, forever (until resumed) or resume */
	Map<String, String> snoozeRule(WebSession session, long guildId, String rawRuleId, SnoozeRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
		java.util.UUID id = parseUuid(rawRuleId, "rule");
		String d = req == null || req.duration() == null ? "" : req.duration().strip();
		switch (d) {
			case "resume" -> timing.resumeRule(guildId, session.userId(), id);
			case "1h" -> timing.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofHours(1));
			case "1d" -> timing.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofDays(1));
			case "1w" -> timing.snoozeRule(guildId, session.userId(), id, java.time.Duration.ofDays(7));
			case "forever" -> timing.snoozeRule(guildId, session.userId(), id, null);
			default -> throw new UserError("Snooze for 1h, 1d or 1w, forever (until you resume it), or resume.");
		}
		return snoozed(guildId, session.userId());
	}

	List<TemporaryInterestDto> addTemporary(WebSession session, long guildId, TemporaryRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
		if (req == null) {
			throw new UserError("Say what to follow, and for how many days.");
		}
		timing.addTemporary(guildId, session.userId(), req.type(), req.value(), req.days());
		return temporaryDtos(guildId, session.userId());
	}

	List<TemporaryInterestDto> removeTemporary(WebSession session, long guildId, String rawId) {
		guard.requireMember(guildId, session.userId());
		if (!timing.removeTemporary(guildId, session.userId(), parseUuid(rawId, "interest"))) {
			throw new WebExceptions.NotFoundException("Not found.");
		}
		return temporaryDtos(guildId, session.userId());
	}

	TopicSaveResponse saveTopics(WebSession session, long guildId, TopicsRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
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
		checks.requireMemberEnrolled(guildId, session.userId());
		if (req.previous() != null) {
			Profile now = profiles.profile(guildId, session.userId());
			requireUnchanged(same(req.previous().keywords(), now.keywords()) && same(req.previous().alwaysKeywords(), now.alwaysKeywords()),
					"keywords");
		}
		profiles.setKeywords(guildId, session.userId(), Keywords.parse(req.watch()), Keywords.parse(req.always()));
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto saveChannels(WebSession session, long guildId, ChannelsRequest req) {
		MemberSnapshot member = checks.requireMemberEnrolled(guildId, session.userId());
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
		checks.requireMemberEnrolled(guildId, session.userId());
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
		checks.requireMemberEnrolled(guildId, session.userId());
		profiles.addPresetKind(guildId, session.userId(), key);
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto addCustomKind(WebSession session, long guildId, AddCustomKindRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
		profiles.addCustomKind(guildId, session.userId(), req == null ? null : req.name(), req == null ? null : req.words());
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}

	ProfileDto removeCustomKind(WebSession session, long guildId, String rawKindId) {
		checks.requireMemberEnrolled(guildId, session.userId());
		if (!profiles.removeCustomKind(guildId, session.userId(), parseUuid(rawKindId, "kind"))) {
			throw new WebExceptions.NotFoundException("Kind not found.");
		}
		return toProfileDto(profiles.profile(guildId, session.userId()));
	}


	EnrollmentDto saveNotifications(WebSession session, long guildId, NotificationsRequest req) {
		checks.requireMemberEnrolled(guildId, session.userId());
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
		MemberSnapshot member = checks.requireMemberEnrolled(guildId, session.userId());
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
		MemberSnapshot member = checks.requireMemberEnrolled(guildId, session.userId());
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
		checks.requireMemberEnrolled(guildId, session.userId());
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
}
