package app.attention.web;

import java.util.List;

import app.attention.web.CommonDtos.*;

/**
 * Member inbox payloads: inbox pages, the cross-server inbox, follow-ups, reminders and feedback.
 * Discord snowflakes are serialized as strings for JavaScript safety.
 */
final class InboxDtos {

	private InboxDtos() {
	}

	record ReminderRequest(String at) {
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

	record FeedbackResultDto(String suggestionDescription, String reason) {
	}

	record FeedbackRequest(boolean useful, String reason) {
	}

	record ApplyFeedbackRequest(String reason) {
	}
}
