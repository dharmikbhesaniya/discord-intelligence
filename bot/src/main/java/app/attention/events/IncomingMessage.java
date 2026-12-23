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
		int attachments, int embeds, int stickers, Origin origin, Extras extras) {

	/** SCHEDULED_EVENT (DEV-27): a server's scheduled event, journaled like a message; its id is the "message" id. */
	public enum Origin { LIVE, BACKFILL, SCHEDULED_EVENT }

	/**
	 * DEV-27: what a message carries besides its plain text. Read only when the server's admin turned that source on.
	 *
	 * @param embedTexts      text of each rich embed (not link previews)
	 * @param attachmentNames file names, never contents
	 * @param forumTags       names of the tags applied to the forum post this message is in
	 */
	public record Extras(List<String> embedTexts, List<String> attachmentNames, List<String> forumTags, boolean ageRestricted) {

		public static final Extras NONE = new Extras(List.of(), List.of(), List.of(), false);

		public Extras {
			embedTexts = List.copyOf(embedTexts);
			attachmentNames = List.copyOf(attachmentNames);
			forumTags = List.copyOf(forumTags);
		}

		public Extras(List<String> embedTexts, List<String> attachmentNames, List<String> forumTags) {
			this(embedTexts, attachmentNames, forumTags, false);
		}
	}

	public IncomingMessage {
		extras = extras == null ? Extras.NONE : extras;
	}

	public IncomingMessage(long guildId, long channelId, Long threadId, long messageId, long authorId, boolean authorIsBot,
			Long webhookId, boolean systemMessage, OffsetDateTime createdAt, OffsetDateTime editedAt, String content,
			List<Long> mentionedUsers, List<Long> mentionedRoles, boolean mentionsEveryone, Long replyToMessageId,
			int attachments, int embeds, int stickers, Origin origin) {
		this(guildId, channelId, threadId, messageId, authorId, authorIsBot, webhookId, systemMessage, createdAt, editedAt, content,
				mentionedUsers, mentionedRoles, mentionsEveryone, replyToMessageId, attachments, embeds, stickers, origin, Extras.NONE);
	}

	/** The same message with other text (DEV-27: plain text plus the sources the server reads). */
	public IncomingMessage withContent(String text) {
		return new IncomingMessage(guildId, channelId, threadId, messageId, authorId, authorIsBot, webhookId, systemMessage,
				createdAt, editedAt, text, mentionedUsers, mentionedRoles, mentionsEveryone, replyToMessageId, attachments,
				embeds, stickers, origin, extras);
	}

	/** The channel the bot must be able to see: the thread if there is one, else the channel. */
	public long sourceChannelId() {
		return threadId != null ? threadId : channelId;
	}

	public IncomingMessage withOrigin(Origin o) {
		return new IncomingMessage(guildId, channelId, threadId, messageId, authorId, authorIsBot, webhookId, systemMessage,
				createdAt, editedAt, content, mentionedUsers, mentionedRoles, mentionsEveryone, replyToMessageId, attachments,
				embeds, stickers, o, extras);
	}
}
