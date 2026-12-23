package app.attention.delivery;

/** Sends one direct message. The JDA implementation talks to Discord; tests use a fake. */
public interface DmSender {

	/** Discord refuses message content longer than this (DEV-20); every DM is composed to fit. */
	int MAX_CHARS = 2000;

	SendResult send(long userId, DmMessage message);

	/** @param actions extra buttons (custom id, label); ids are signed by the caller */
	record DmMessage(String text, String jumpUrl, java.util.List<Action> actions) {

		public DmMessage(String text, String jumpUrl) {
			this(text, jumpUrl, java.util.List.of());
		}
	}

	record Action(String customId, String label) {
	}

	sealed interface SendResult {
		record Sent(long discordMessageId) implements SendResult { }
		/** Discord error 50007: the member's privacy settings block DMs from this bot. */
		record DmClosed() implements SendResult { }
		record Retryable(String error) implements SendResult { }
		record Fatal(String error) implements SendResult { }
	}
}
