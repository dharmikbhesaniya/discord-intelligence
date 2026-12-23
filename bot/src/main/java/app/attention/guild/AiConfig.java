package app.attention.guild;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * This host's AI settings, read once (P68, P69): which roles are set up and with which keys. Shared by the Discord admin
 * commands and the web dashboard, so they can't disagree. Admins still turn AI on per server.
 */
@Component
public class AiConfig {

	private final boolean jevOn;
	private final String writerName;

	public AiConfig(@Value("${attention.model.decision:auto}") String decision, @Value("${attention.model.writer:auto}") String writer,
			@Value("${attention.model.jev.api-key:}") String jevKey, @Value("${attention.model.claude.api-key:}") String claudeKey,
			@Value("${attention.model.openai.api-key:}") String openAiKey) {
		this.jevOn = AiSetup.jevOn(decision, jevKey);
		this.writerName = AiSetup.writerName(writer, claudeKey, openAiKey);
	}

	/** Some AI is set up: Jev for decisions, or the chosen writer with its key. */
	public boolean configured() {
		return jevOn || writerName != null;
	}

	/** Jev is set up to make the judgment calls. */
	public boolean jevOn() {
		return jevOn;
	}

	/** "Claude (Anthropic)", "ChatGPT (OpenAI)", or null when no writer is set up. */
	public String writerName() {
		return writerName;
	}
}
