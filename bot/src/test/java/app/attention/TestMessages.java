package app.attention;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import app.attention.events.IncomingMessage;

/** Builds test messages. All ids are fake. */
public final class TestMessages {

	/** The standard sample outage: a severe incident every outage test posts. */
	public static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	private TestMessages() {
	}

	/** A plain live message by a person, sent now: no mentions, reply, attachments, embeds or extras. */
	public static IncomingMessage live(long guildId, long channelId, Long threadId, long messageId, long authorId, String text) {
		return new IncomingMessage(guildId, channelId, threadId, messageId, authorId, false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
	}
}
