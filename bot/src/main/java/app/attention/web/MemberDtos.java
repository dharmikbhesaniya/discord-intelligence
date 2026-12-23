package app.attention.web;

import java.util.List;
import java.util.Map;

import app.attention.web.CommonDtos.*;

/**
 * Member settings page payloads: workspace, enrollment, profile, rules and kinds, and the requests that change them.
 * Discord snowflakes are serialized as strings for JavaScript safety.
 */
final class MemberDtos {

	private MemberDtos() {
	}

	record CustomRuleDto(
			String id,
			String name,
			List<String> phrases,
			boolean allPhrases,
			List<String> topics,
			List<String> eventTypes,
			List<String> channelIds,
			String action,
			String description,
			boolean aiDrafted,
			/** DEV-14: what would silently overrule this rule, or be silenced by it; empty when nothing. */
			List<String> warnings) {
	}

	record EnrollmentDto(
			String status,
			int consentVersion,
			String deliveryMode,
			String digestTime,
			String timezone,
			String quietStart,
			String quietEnd,
			int hourlyCap,
			boolean dmAvailable,
			Boolean skipNativePings,
			Boolean ageRestrictedOptIn) {
	}

	record ProfileDto(
			List<String> topics,
			List<String> mutedTopics,
			List<String> keywords,
			List<String> alwaysKeywords,
			List<String> highChannelIds,
			List<String> ignoredChannelIds,
			List<String> eventTypes,
			List<CustomRuleDto> rules,
			List<CustomKindDto> customKinds) {
	}

	/** A member's own kind of message (P67). */
	record CustomKindDto(String id, String name, List<String> phrases, boolean following) {
	}

	record AddCustomKindRequest(String name, String words) {
	}

	record MemberWorkspaceResponse(
			String guildId,
			String guildName,
			String guildIconUrl,
			boolean intelligenceEnabled,
			boolean allowDm,
			boolean limitedMode,
			boolean canManageServer,
			int requiredConsentVersion,
			String consentNotice,
			EnrollmentDto enrollment,
			ProfileDto profile,
			List<ChannelDto> visibleChannels,
			List<String> builtInTopics,
			List<ServerTopicDto> serverTopics,
			List<OptionDto> eventTypeOptions,
			List<OptionDto> deliveryModeOptions,
			List<OptionDto> feedbackReasonOptions,
			List<KindPresetDto> kindPresets,
			Map<String, String> snoozedUntil,
			List<TemporaryInterestDto> temporary,
			List<SetupTemplateDto> setupTemplates) {
	}

	/** DEV-31: a guided starting point; it only pre-fills the opt-in form. */
	record SetupTemplateDto(String id, String name, String description, List<String> topics, List<String> eventTypes, String deliveryMode) {
	}

	/** DEV-28: a topic or keyword followed until {@code until} (ISO instant). */
	record TemporaryInterestDto(String id, String type, String value, String until) {
	}

	record SnoozeRequest(String duration) {
	}

	record TemporaryRequest(String type, String value, int days) {
	}

	/** DEV-11: a ready-made kind the member can add in one click. */
	record KindPresetDto(String key, String name, List<String> words) {
	}

	record TopicSaveResponse(String warning, List<String> watchedTopics, List<String> mutedTopics) {
	}

	record PreferencesRequest(Boolean combineDigests) {
	}

	record PreferencesDto(boolean combineDigests) {
	}

	record OptInRequest(List<String> topics, List<String> eventTypes, String deliveryMode) {
	}

	/** @param previous DEV-24: the settings the page loaded (optional); a section changed since then is refused with 409 */
	record TopicsRequest(List<String> watch, List<String> mute, ProfileDto previous) {
	}

	record KeywordsRequest(String watch, String always, ProfileDto previous) {
	}

	record ChannelsRequest(List<String> highChannelIds, List<String> ignoredChannelIds, ProfileDto previous) {
	}

	/** @param customKindIds the member's own kinds to follow; null leaves them as they are */
	record EventsRequest(List<String> eventTypes, List<String> customKindIds, ProfileDto previous) {
	}

	/** @param skipNativePings null = unchanged */
	record NotificationsRequest(String deliveryMode, String digestTime, String quietHours, String timezone, String hourlyCap,
			EnrollmentDto previous, Boolean skipNativePings, Boolean ageRestrictedOptIn) {
	}

	record CustomRuleRequest(
			String name,
			List<String> phrases,
			boolean allPhrases,
			List<String> topics,
			List<String> eventTypes,
			List<String> channelIds,
			String action) {
	}

	record ProposeRuleRequest(String description) {
	}
}
