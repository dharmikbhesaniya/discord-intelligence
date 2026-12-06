package app.attention.events;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * A Discord message (create or edit) in a form independent of JDA, so ingestion can be tested and
 * replayed without Discord. {@code channelId} is the text/announcement/forum channel; for a message in
 * a thread or forum post it is the thread's parent and {@code threadId} is the thread.
 *
 * @param systemMessage true for joins, pins, boosts and other non-conversation types (V-ING-02)
 * @param webhookId     non-null when posted by a webhook
 */
public record IncomingMessage(long guildId, long channelId, Long threadId, long messageId, long authorId, boolean authorIsBot,
		Long webhookId, boolean systemMessage, OffsetDateTime createdAt, OffsetDateTime editedAt, String content,
		List<Long> mentionedUsers, List<Long> mentionedRoles, boolean mentionsEveryone, Long replyToMessageId,
		int attachments, int embeds, int stickers, Origin origin) {

	public enum Origin { LIVE, BACKFILL }

	/** The channel the bot must be able to see: the thread if there is one, else the channel. */
	public long sourceChannelId() {
		return threadId != null ? threadId : channelId;
	}

	public IncomingMessage withOrigin(Origin o) {
		return new IncomingMessage(guildId, channelId, threadId, messageId, authorId, authorIsBot, webhookId, systemMessage,
				createdAt, editedAt, content, mentionedUsers, mentionedRoles, mentionsEveryone, replyToMessageId, attachments,
				embeds, stickers, o);
	}
}
