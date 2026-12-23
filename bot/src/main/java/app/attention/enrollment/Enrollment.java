package app.attention.enrollment;

import java.time.LocalTime;

/** A member's participation and delivery settings in one server (blueprint §7 member_enrollment). */
public record Enrollment(long guildId, long userId, Status status, int consentVersion, DeliveryMode deliveryMode,
		LocalTime digestTime, String timezone, LocalTime quietStart, LocalTime quietEnd, int hourlyCap,
		boolean skipNativePings, boolean dmAvailable, boolean ageRestrictedOptIn) {

	public Enrollment(long guildId, long userId, Status status, int consentVersion, DeliveryMode deliveryMode, LocalTime digestTime,
			String timezone, LocalTime quietStart, LocalTime quietEnd, int hourlyCap, boolean skipNativePings, boolean dmAvailable) {
		this(guildId, userId, status, consentVersion, deliveryMode, digestTime, timezone, quietStart, quietEnd, hourlyCap, skipNativePings,
				dmAvailable, false);
	}

	public enum Status { OPTED_IN, PAUSED, LEFT }

	/** Mirrors contracts policy-v1.json delivery_modes. */
	public enum DeliveryMode {
		IMMEDIATE("Immediate — notify me right away when it matters"),
		IMPORTANT_ONLY("Important only — push only critical alerts and my 'always' keywords"),
		DIGEST_ONLY("Digest only — one summary a day, except critical alerts"),
		QUIET("Quiet — never notify; I'll check /inbox");

		public final String label;

		DeliveryMode(String label) {
			this.label = label;
		}
	}
}
