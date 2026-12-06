package app.attention.attention;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A stored decision, for the inbox, digests, explanations and feedback. */
public record DecisionView(UUID decisionId, UUID eventId, long guildId, long userId, String outcome, BigDecimal score,
		Map<String, Object> components, List<String> reasons, int policyVersion, String modelVersion, OffsetDateTime createdAt) {

	public String eventType() {
		return String.valueOf(components.getOrDefault("event_type", "OTHER"));
	}

	/** Detail values of reasons like "TOPIC:redis" for a given kind. */
	public List<String> details(String kind) {
		return reasons.stream().filter(r -> r.startsWith(kind + ":")).map(r -> r.substring(kind.length() + 1)).toList();
	}

	public boolean has(String reason) {
		return reasons.contains(reason);
	}
}
