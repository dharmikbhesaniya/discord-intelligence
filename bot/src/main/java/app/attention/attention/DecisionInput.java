package app.attention.attention;

/**
 * Everything the decision table needs for one (message revision, member). Mirrors the golden-case input in
 * bot/contracts/schemas/decision-case.schema.json so the contract tests feed it directly.
 */
public record DecisionInput(String eventType, double urgency, double actionability, double confidence, double relevance,
		double explicit, double ageMinutes, boolean backfill, boolean escalation, String enrollment, boolean canView,
		boolean ruleNever, boolean ruleAlways, boolean nativelyPinged, boolean skipNativePings, boolean inQuietHours,
		boolean cooldownActive, boolean hourlyCapReached, String deliveryMode) {
}
