package app.attention.understanding;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The decision model, TypeSafe Jev (bot blueprint §8.4, P69): the only AI that makes judgment calls, and only where the
 * rules are unsure. Provider-neutral at this boundary: input is redacted text, allowed answers and interest labels, never
 * member identities.
 */
public interface DecisionModel {

	String name();

	/**
	 * One call that answers only what was asked: the kind of message, urgency and actionability (when
	 * {@code allowedEventTypes} isn't empty) and, for each interest, how likely the message is about it.
	 *
	 * @throws ModelUnavailable on timeout, rate limit, server error, or when no answer at all is usable
	 */
	Understood understand(UnderstandRequest request, Duration timeout);

	/**
	 * Close calls: for each label (why a member would hear about the message), how likely it needs their attention right
	 * now rather than in their digest.
	 *
	 * @return one probability per label, {@code NaN} where the answer was missing or invalid
	 * @throws ModelUnavailable on timeout, rate limit, server error, or when no answer is usable
	 */
	List<Double> closeCalls(String text, List<String> labels, Duration timeout);

	/** DEV-17: the model id shown to admins (e.g. "jev-1.16.0"); the provider name by default. */
	default String model() {
		return name();
	}

	/** DEV-17: a private check that this service accepts the key; never throws. Stand-ins (tests) are always working. */
	default ProviderHealth check(Duration timeout) {
		return ProviderHealth.working();
	}

	/** Classification only (kept for the real-key comparison test). */
	default ModelSignals evaluate(ModelRequest request, Duration timeout) {
		return understand(new UnderstandRequest(request.text(), request.allowedEventTypes(), List.of()), timeout).signals()
				.orElseThrow(() -> new ModelUnavailable("answer out of range"));
	}

	/** @param text redacted, ≤ 1,000 characters (V-AI-02) */
	record ModelRequest(String text, List<String> allowedEventTypes) {
	}

	/**
	 * @param text              redacted, ≤ 1,000 characters (V-AI-02)
	 * @param allowedEventTypes empty = don't classify (the rules were sure)
	 * @param interests         empty = no meaning match
	 */
	record UnderstandRequest(String text, List<String> allowedEventTypes, List<InterestQuestion> interests) {
	}

	/** A topic or kind members follow, in their words (redacted); never who follows it. */
	record InterestQuestion(String label, List<String> hints) {
	}

	/**
	 * @param signals     the classification, when asked and valid
	 * @param interestYes one probability per interest asked, {@code NaN} where missing or invalid
	 */
	record Understood(Optional<ModelSignals> signals, List<Double> interestYes) {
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
