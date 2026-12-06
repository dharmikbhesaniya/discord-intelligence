package app.attention.events;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** Builders for test messages. Ids follow the M0 fixture guild. */
final class Messages {

	static final long GUILD = 900000000000000001L;
	static final long BACKEND_CH = 900000000000000203L;
	static final long RANDOM_CH = 900000000000000207L;
	static final long AUTHOR = 900000000000000302L;

	private Messages() {
	}

	static IncomingMessage message(long messageId, long channelId, String text) {
		return new IncomingMessage(GUILD, channelId, null, messageId, AUTHOR, false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE);
	}

	static IncomingMessage edited(IncomingMessage m, String text, OffsetDateTime editedAt) {
		return new IncomingMessage(m.guildId(), m.channelId(), m.threadId(), m.messageId(), m.authorId(), m.authorIsBot(),
				m.webhookId(), m.systemMessage(), m.createdAt(), editedAt, text, m.mentionedUsers(), m.mentionedRoles(),
				m.mentionsEveryone(), m.replyToMessageId(), m.attachments(), m.embeds(), m.stickers(), m.origin());
	}

	static IncomingMessage bot(IncomingMessage m, boolean isBot, Long webhookId) {
		return new IncomingMessage(m.guildId(), m.channelId(), m.threadId(), m.messageId(), m.authorId(), isBot, webhookId,
				m.systemMessage(), m.createdAt(), m.editedAt(), m.content(), m.mentionedUsers(), m.mentionedRoles(),
				m.mentionsEveryone(), m.replyToMessageId(), m.attachments(), m.embeds(), m.stickers(), m.origin());
	}

	static IncomingMessage system(IncomingMessage m) {
		return new IncomingMessage(m.guildId(), m.channelId(), m.threadId(), m.messageId(), m.authorId(), m.authorIsBot(),
				m.webhookId(), true, m.createdAt(), m.editedAt(), m.content(), m.mentionedUsers(), m.mentionedRoles(),
				m.mentionsEveryone(), m.replyToMessageId(), m.attachments(), m.embeds(), m.stickers(), m.origin());
	}
}
