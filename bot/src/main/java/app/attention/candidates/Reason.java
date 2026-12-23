package app.attention.candidates;

/** Why a member became a candidate. Strength orders candidates when the cap is reached (V-AUTH-06). */
public enum Reason {
	ALWAYS_KEYWORD(1.0),
	/** A member's own rule set to "notify me right away" (P62). */
	CUSTOM_NOTIFY(1.0),
	MENTIONED(0.95),
	ROLE_MENTIONED(0.8),
	KEYWORD(0.8),
	/** A member's own rule set to "treat as important" (P62). */
	CUSTOM_RULE(0.85),
	TOPIC(0.8),
	CHANNEL_HIGH(0.8),
	/** DEV-28: a member's own rule set to "only in my digest". */
	CUSTOM_DIGEST(0.8),
	/** A word of one of the member's own kinds of message (P67). */
	CUSTOM_KIND(0.8),
	/** The optional AI found the message is about a topic or own kind the member follows, without its words (P68). */
	MEANING(0.7),
	EVENT_TYPE(0.6),
	EVERYONE_MENTIONED(0.3);

	public final double strength;

	Reason(double strength) {
		this.strength = strength;
	}
}
