package app.attention.web;

import java.util.List;
import java.util.Map;

/** Web API payload records (Discord snowflakes are serialized as strings for JavaScript safety). */
final class DashboardDtos {

	private DashboardDtos() {
	}

	record ServerListResponse(
			List<ActiveServerSummary> servers,
			List<InvitableServerSummary> invitableServers,
			String botInviteUrl) {
	}

	record ActiveServerSummary(
			String guildId,
			String name,
			String iconUrl,
			boolean intelligenceEnabled,
			boolean canManageServer,
			long optedInMembers,
			String enrollmentStatus) {
	}

	record InvitableServerSummary(
			String guildId,
			String name,
			String iconUrl,
			String inviteUrl) {
	}

	record OptionDto(String id, String label, String description) {
	}

	record ChannelDto(String id, String name, String type, boolean isPrivate, boolean botHasAccess) {
	}

	record RoleDto(String id, String name, int colorRgb) {
	}

	record ServerTopicDto(String id, List<String> terms) {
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

	record ReminderRequest(String at) {
	}

	/** DEV-11: a ready-made kind the member can add in one click. */
	record KindPresetDto(String key, String name, List<String> words) {
	}

	record TopicSaveResponse(String warning, List<String> watchedTopics, List<String> mutedTopics) {
	}

	record InboxItemDto(
			String decisionId,
			String eventType,
			String outcome,
			String score,
			String text,
			String channelId,
			String channelName,
			String jumpUrl,
			String createdAt,
			String explanation,
			List<String> reasons) {
	}

	record InboxPageResponse(int page, boolean hasMore, List<InboxItemDto> items) {
	}

	/** DEV-25: one item of the cross-server inbox, with the server it came from. */
	record EverywhereItemDto(String guildId, String guildName, String messageId, InboxItemDto item, boolean saved) {
	}

	/** DEV-25: a server the member has settings in but can't use now; its items aren't shown. */
	record UnavailableServerDto(String guildId, String guildName, String reason, String message) {
	}

	record ServerOptionDto(String guildId, String name) {
	}

	/** DEV-25: the "All servers" inbox page; {@code servers} lists those it can include (for the server filter). */
	record EverywhereResponse(int page, boolean hasMore, List<EverywhereItemDto> items, List<UnavailableServerDto> unavailable,
			List<ServerOptionDto> servers, List<OptionDto> kinds, boolean combineDigests) {
	}

	/** DEV-26: one follow-up; {@code evidence} says why, "as written" marking text copied from the message. */
	record FollowUpDto(String guildId, String guildName, String messageId, String eventType, List<String> kinds, List<String> evidence,
			String state, String text, String channelName, String jumpUrl, String createdAt, String reminderAt) {
	}

	record TimelineEntryDto(String label, String text, String channelName, String jumpUrl, String at) {
	}

	record TimelineDto(String guildId, String guildName, String eventType, String state, Integer confirmedBy, List<TimelineEntryDto> entries) {
	}

	record FollowUpsResponse(List<FollowUpDto> items, List<TimelineDto> incidents, List<UnavailableServerDto> unavailable) {
	}

	record FollowUpStateRequest(String state) {
	}

	record PreferencesRequest(Boolean combineDigests) {
	}

	record PreferencesDto(boolean combineDigests) {
	}

	record FeedbackResultDto(String suggestionDescription, String reason) {
	}

	record ShareDto(String channelId, String channelName, String roleId, String roleName) {
	}

	record AuditEntryDto(long id, String actorId, String action, String details, String at) {
	}

	record AdminPolicyDto(
			int version,
			boolean intelligenceEnabled,
			boolean allowDm,
			boolean allowModel,
			boolean allChannels,
			boolean excludePrivate,
			int contentTtlHours,
			int retentionDays,
			List<String> includedChannelIds,
			List<String> excludedChannelIds,
			SourcesDto sources) {
	}

	/** DEV-27: optional message sources, each off until an admin turns it on. */
	/** @param ageRestricted null (older clients) = unchanged */
	record SourcesDto(boolean embeds, boolean attachmentNames, boolean forumTags, boolean scheduledEvents, Boolean ageRestricted) {
	}

	record AdminWorkspaceResponse(
			String guildId,
			String guildName,
			boolean limitedMode,
			boolean modelAvailable,
			String modelNotice,
			long optedInMembers,
			long gatewayPingMs,
			long connectedServers,
			long uptimeSeconds,
			AdminPolicyDto policy,
			List<ChannelDto> channels,
			List<RoleDto> roles,
			List<String> builtInTopics,
			List<ServerTopicDto> serverTopics,
			List<ShareDto> shares,
			List<AuditEntryDto> auditLog,
			/** DEV-17: whether each configured AI service really works (never a key); null when no AI is set up. */
			String aiStatus) {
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

	record FeedbackRequest(boolean useful, String reason) {
	}

	record ApplyFeedbackRequest(String reason) {
	}

	record UpdateAdminPolicyRequest(
			int version,
			boolean intelligenceEnabled,
			boolean allowDm,
			boolean allowModel,
			boolean confirmModelNotice,
			boolean allChannels,
			boolean excludePrivate,
			int retentionDays,
			int contentTtlHours,
			List<String> includedChannelIds,
			List<String> excludedChannelIds,
			SourcesDto sources) {
	}

	record UpsertServerTopicRequest(String words) {
	}

	record AddShareRequest(String channelId, String roleId) {
	}
}
