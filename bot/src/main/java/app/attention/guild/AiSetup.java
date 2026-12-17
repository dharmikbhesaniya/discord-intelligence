package app.attention.guild;

/**
 * Whether this host has any AI set up (P68, P69), from the raw settings: Jev for decisions, or the chosen writer (Claude
 * or ChatGPT) with its key. Read from plain values because the guild module can't depend on the understanding module
 * (which depends on it). Admins still turn AI on per server.
 */
public final class AiSetup {

	private AiSetup() {
	}

	public static boolean configured(String decision, String writer, String jevKey, String claudeKey, String openAiKey) {
		return jevOn(decision, jevKey) || writerName(writer, claudeKey, openAiKey) != null;
	}

	private static boolean has(String key) {
		return key != null && !key.isBlank();
	}

	/** "Claude (Anthropic)", "ChatGPT (OpenAI)", or null when no writer is set up. */
	public static String writerName(String writer, String claudeKey, String openAiKey) {
		return switch (writer == null ? "auto" : writer) {
			case "auto" -> has(claudeKey) ? "Claude (Anthropic)" : has(openAiKey) ? "ChatGPT (OpenAI)" : null;
			case "claude" -> has(claudeKey) ? "Claude (Anthropic)" : null;
			case "openai" -> has(openAiKey) ? "ChatGPT (OpenAI)" : null;
			default -> null;
		};
	}

	/** Jev is set up to make the judgment calls. */
	public static boolean jevOn(String decision, String jevKey) {
		return !"none".equals(decision) && has(jevKey);
	}
}
