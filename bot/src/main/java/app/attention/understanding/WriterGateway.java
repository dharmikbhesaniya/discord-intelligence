package app.attention.understanding;

import java.time.Duration;
import java.util.Map;

/**
 * One structured request to the writer model, Claude or ChatGPT (P68, P69). It only writes text (summaries, rule
 * drafts); it never makes decisions. The answer is JSON that follows {@code schema}; callers still validate every value.
 * Text sent here must already be redacted (V-AI-02). Tests replace this with a fake.
 */
public interface WriterGateway {

	/** "claude" or "openai": names the circuit breaker and the metrics. */
	String provider();

	/** The model id answering, e.g. "claude-haiku-5-5" or "gpt-6-luna". */
	String model();

	/** DEV-17: a private check that this service accepts the key (a free model list); never throws. */
	default ProviderHealth check(java.time.Duration timeout) {
		return ProviderHealth.working();
	}

	/**
	 * @return the JSON answer
	 * @throws DecisionModel.ModelUnavailable on timeout, rate limit, server error, refusal or a cut-off answer
	 */
	String ask(Ask ask, Duration timeout);

	/**
	 * @param purpose  short name for metrics, the schema name and tests ("rule_draft", "summary")
	 * @param system   instructions (stable across calls, so the API can cache them)
	 * @param user     the data to work on
	 * @param schema   strict JSON schema the answer must follow (every property required, no extra properties)
	 */
	record Ask(String purpose, String system, String user, Map<String, Object> schema, int maxTokens) {
	}
}
