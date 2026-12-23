package app.attention.understanding;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * DEV-17: checks each configured AI service privately — at startup (in the background) and every 6 hours — and says whether
 * it works: working, key rejected, or unreachable. A rejected key stops that service being called (the rules decide alone
 * without Jev; no drafts or summaries without the writer) until the key is replaced and the bot restarted. Unreachable is not
 * treated as rejected: the breaker handles outages. The writer never stands in for Jev.
 */
@Component
public class AiHealth implements app.attention.guild.AiStatusSource {

	private static final Logger log = LoggerFactory.getLogger(AiHealth.class);
	static final Duration CHECK_TIMEOUT = Duration.ofSeconds(10);

	private final DecisionModel jev;
	private final WriterGateway writer;
	private volatile ProviderHealth jevHealth;
	private volatile ProviderHealth writerHealth;

	@org.springframework.beans.factory.annotation.Autowired
	AiHealth(ObjectProvider<DecisionModel> jev, ObjectProvider<WriterGateway> writer) {
		this(jev.getIfAvailable(), writer.getIfAvailable());
	}

	/** For tests: either may be null (not configured). */
	AiHealth(DecisionModel jev, WriterGateway writer) {
		this.jev = jev;
		this.writer = writer;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onStartup() {
		if (jev != null || writer != null) {
			Thread.ofVirtual().name("ai-health").start(this::checkNow);
		}
	}

	@Scheduled(fixedDelayString = "PT6H", initialDelayString = "PT6H")
	void recheck() {
		checkNow();
	}

	/** Checks every configured service now and logs the result (one line, no keys). */
	public void checkNow() {
		if (jev != null) {
			jevHealth = jev.check(CHECK_TIMEOUT);
		}
		if (writer != null) {
			writerHealth = writer.check(CHECK_TIMEOUT);
		}
		if (jev != null || writer != null) {
			log.info("AI check: {}", summary());
		}
	}

	/** False only when Jev's key was rejected (unknown or unreachable still try). */
	public boolean jevUsable() {
		return jevHealth == null || jevHealth.state() != ProviderHealth.State.KEY_REJECTED;
	}

	/** False only when the writer's key was rejected. */
	public boolean writerUsable() {
		return writerHealth == null || writerHealth.state() != ProviderHealth.State.KEY_REJECTED;
	}

	@Override
	public String summary() {
		if (jev == null && writer == null) {
			return "AI: not configured — the rules decide alone";
		}
		String j = jev == null ? "Jev: not configured — the rules decide alone"
				: "Jev (" + jev.model() + "): " + words(jevHealth, " — the rules decide alone");
		String w = writer == null ? "writer: not configured"
				: ("openai".equals(writer.provider()) ? "ChatGPT" : "Claude") + " (" + writer.model() + "): "
						+ words(writerHealth, " — no AI drafts or summaries");
		return j + " · " + w;
	}

	private static String words(ProviderHealth h, String whenRejected) {
		if (h == null) {
			return "not checked yet";
		}
		String detail = h.detail() == null || h.detail().isBlank() ? "" : " (" + h.detail() + ")";
		return switch (h.state()) {
			case WORKING -> "working";
			case KEY_REJECTED -> "key rejected" + detail + whenRejected;
			case UNREACHABLE -> "unreachable" + detail;
		};
	}

	/** Tests: set what the last check found (null = not checked). */
	void force(ProviderHealth jevResult, ProviderHealth writerResult) {
		this.jevHealth = jevResult;
		this.writerHealth = writerResult;
	}
}
