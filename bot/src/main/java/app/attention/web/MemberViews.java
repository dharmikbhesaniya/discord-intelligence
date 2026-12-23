package app.attention.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.inbox.FeedbackService;
import app.attention.profile.CustomRule;
import app.attention.profile.EventTypes;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService.ChannelChoice;
import app.attention.web.CommonDtos.*;
import app.attention.web.MemberDtos.*;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;

/** Static mapping, parsing and comparison helpers shared by the member dashboard services. */
final class MemberViews {

	private MemberViews() {
	}

	static UUID parseUuid(String raw, String what) {
		try {
			return UUID.fromString(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Invalid " + what + " id.");
		}
	}

	static List<ChannelChoice> toChannelChoices(List<String> rawIds, MemberSnapshot member, GuildSnapshot snap) {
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
	static void requireUnchanged(boolean unchanged, String what) {
		if (!unchanged) {
			throw new UserError("Your " + what + " were changed by someone else since this page loaded (in Discord or another tab). "
					+ "Nothing was saved; the page now shows the current settings.");
		}
	}

	static boolean same(java.util.Collection<String> seen, java.util.Collection<String> now) {
		return new java.util.HashSet<>(seen == null ? List.of() : seen).equals(new java.util.HashSet<>(now == null ? List.of() : now));
	}

	static List<String> following(ProfileDto p) {
		return p.customKinds() == null ? List.of() : p.customKinds().stream().filter(CustomKindDto::following).map(CustomKindDto::id).toList();
	}

	static String blank(String s) {
		return s == null ? "" : s;
	}

	static EnrollmentDto toEnrollmentDto(Enrollment e) {
		if (e == null) {
			return null;
		}
		return new EnrollmentDto(e.status().name(), e.consentVersion(), e.deliveryMode().name(),
				e.digestTime().toString(), e.timezone(),
				e.quietStart() == null ? "" : e.quietStart().toString(),
				e.quietEnd() == null ? "" : e.quietEnd().toString(),
				e.hourlyCap(), e.dmAvailable(), e.skipNativePings(), e.ageRestrictedOptIn());
	}

	static ProfileDto toProfileDto(Profile p) {
		List<String> high = new ArrayList<>();
		List<String> ignored = new ArrayList<>();
		p.channels().forEach((id, level) -> (level == Profile.ChannelLevel.HIGH ? high : ignored).add(String.valueOf(id)));
		return new ProfileDto(List.copyOf(p.topics()), List.copyOf(p.mutedTopics()), List.copyOf(p.keywords()),
				List.copyOf(p.alwaysKeywords()), high, ignored, List.copyOf(p.eventTypes()),
				p.rules().stream().map(MemberViews::toRuleDto).toList(),
				p.customKinds().stream().map(k -> new CustomKindDto(k.id().toString(), k.name(), k.phrases(), k.following())).toList());
	}

	static CustomRuleDto toRuleDto(CustomRule r) {
		return toRuleDto(r, false);
	}

	static CustomRuleDto toRuleDto(CustomRule r, boolean aiDrafted) {
		return toRuleDto(r, aiDrafted, List.of());
	}

	static CustomRuleDto toRuleDto(CustomRule r, boolean aiDrafted, List<String> warnings) {
		return new CustomRuleDto(r.id() == null ? null : r.id().toString(), r.name(), r.phrases(), r.allPhrases(),
				List.copyOf(r.topics()), List.copyOf(r.eventTypes()),
				r.channels().stream().map(String::valueOf).sorted().toList(), r.action().name(), r.describe(), aiDrafted, warnings);
	}

	static List<OptionDto> eventTypeOptions() {
		return EventTypes.LABELS.entrySet().stream().map(e -> new OptionDto(e.getKey(), e.getValue(), "")).toList();
	}

	static List<OptionDto> deliveryModeOptions() {
		return Arrays.stream(Enrollment.DeliveryMode.values()).map(m -> {
			int idx = m.label.indexOf('—');
			String title = idx > 0 ? m.label.substring(0, idx).strip() : m.name();
			String desc = idx > 0 ? m.label.substring(idx + 1).strip() : m.label;
			return new OptionDto(m.name(), title, desc);
		}).toList();
	}

	static List<OptionDto> feedbackReasonOptions() {
		return Arrays.stream(FeedbackService.Reason.values())
				.map(r -> new OptionDto(r.name(), r.label, ""))
				.toList();
	}

	static Enrollment.DeliveryMode parseDeliveryMode(String raw) {
		try {
			return Enrollment.DeliveryMode.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid delivery mode.");
		}
	}

	static CustomRule.Action parseRuleAction(String raw) {
		try {
			return CustomRule.Action.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid rule action (NOTIFY, IMPORTANT, or NEVER).");
		}
	}

	static FeedbackService.Reason parseFeedbackReason(String raw) {
		try {
			return FeedbackService.Reason.valueOf(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new UserError("Pick a valid feedback reason.");
		}
	}
}
