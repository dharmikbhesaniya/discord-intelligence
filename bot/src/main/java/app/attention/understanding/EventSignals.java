package app.attention.understanding;

import java.util.List;

/**
 * What a message is about, computed once per message revision (contracts schemas/event-signals.schema.json).
 * All values are in [0,1]; {@code source} is "rules" or "model:&lt;name&gt;".
 */
public record EventSignals(String eventType, List<String> topics, double urgency, double actionability, double significance,
		double confidence, String source) {

	public static final List<String> SEVERE = List.of("INCIDENT", "SECURITY_ALERT");
}
