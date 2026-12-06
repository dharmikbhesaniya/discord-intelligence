package app.attention.understanding;

import java.time.Duration;
import java.util.List;

/**
 * A structured model that refines rule-based understanding (bot blueprint §8.4). Implementations must be
 * provider-neutral at this boundary: input is redacted text plus allowed answers, never member identities.
 */
public interface DecisionModel {

	String name();

	/** @throws ModelUnavailable on timeout, rate limit, server error or an invalid answer */
	ModelSignals evaluate(ModelRequest request, Duration timeout);

	/** @param text redacted, ≤ 1,000 characters (V-AI-02) */
	record ModelRequest(String text, List<String> allowedEventTypes) {
	}

	/** Validated answer (V-AI-03): type is one of the allowed ones; all numbers in [0,1]. */
	record ModelSignals(String eventType, double urgency, double actionability, double confidence, String modelVersion) {
	}

	class ModelUnavailable extends RuntimeException {
		public ModelUnavailable(String message) {
			super(message);
		}
	}
}
