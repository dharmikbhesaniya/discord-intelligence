package app.attention.delivery;

/** Sends one direct message. The JDA implementation talks to Discord; tests use a fake. */
public interface DmSender {

	SendResult send(long userId, DmMessage message);

	record DmMessage(String text, String jumpUrl) {
	}

	sealed interface SendResult {
		record Sent(long discordMessageId) implements SendResult { }
		/** Discord error 50007: the member's privacy settings block DMs from this bot. */
		record DmClosed() implements SendResult { }
		record Retryable(String error) implements SendResult { }
		record Fatal(String error) implements SendResult { }
	}
}
