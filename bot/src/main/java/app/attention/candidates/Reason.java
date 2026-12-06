package app.attention.candidates;

/** Why a member became a candidate. Strength orders candidates when the cap is reached (V-AUTH-06). */
public enum Reason {
	ALWAYS_KEYWORD(1.0),
	MENTIONED(0.95),
	ROLE_MENTIONED(0.8),
	KEYWORD(0.8),
	TOPIC(0.8),
	CHANNEL_HIGH(0.8),
	EVENT_TYPE(0.6),
	EVERYONE_MENTIONED(0.3);

	public final double strength;

	Reason(double strength) {
		this.strength = strength;
	}
}
