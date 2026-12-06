package app.attention.events;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * One journaled message revision as seen by later stages. {@code text} is the normalized plain text while it is
 * still stored (null when expired, deleted, never stored, or empty).
 */
public record JournaledMessage(UUID eventId, long guildId, long channelId, Long threadId, long messageId, int revision,
		String op, String origin, long authorId, OffsetDateTime createdAt, String text, List<Long> mentionedUsers,
		List<Long> mentionedRoles, boolean mentionsEveryone, OffsetDateTime receivedAt) {

	public boolean backfill() {
		return "BACKFILL".equals(origin);
	}

	public String jumpUrl() {
		return "https://discord.com/channels/%d/%d/%d".formatted(guildId, threadId != null ? threadId : channelId, messageId);
	}
}
