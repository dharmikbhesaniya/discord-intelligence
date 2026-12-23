package app.attention.enrollment;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code member_enrollment}: a member's participation and delivery settings in one server. */
@Entity
@Table(name = "member_enrollment")
@IdClass(MemberEnrollmentEntity.Key.class)
class MemberEnrollmentEntity {

	record Key(Long guildId, Long userId) implements Serializable {
		Key() {
			this(null, null);
		}
	}

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Id
	@Column(name = "user_id")
	private Long userId;

	/** OPTED_IN, PAUSED or LEFT. */
	@Column(name = "status", nullable = false)
	private String status;

	@Column(name = "consent_version", nullable = false)
	private int consentVersion;

	@Column(name = "delivery_mode", nullable = false)
	private String deliveryMode;

	@Column(name = "digest_time", nullable = false)
	private LocalTime digestTime;

	@Column(name = "timezone", nullable = false)
	private String timezone;

	@Column(name = "quiet_start")
	private LocalTime quietStart;

	@Column(name = "quiet_end")
	private LocalTime quietEnd;

	@Column(name = "max_immediate_per_hour", nullable = false)
	private int maxImmediatePerHour;

	@Column(name = "skip_native_pings", nullable = false)
	private boolean skipNativePings;

	@Column(name = "dm_available", nullable = false)
	private boolean dmAvailable;

	@Column(name = "enrolled_at", insertable = false, updatable = false)
	private Instant enrolledAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "last_digest_on")
	private LocalDate lastDigestOn;

	@Column(name = "age_restricted_opt_in", nullable = false)
	private boolean ageRestrictedOptIn;

	protected MemberEnrollmentEntity() {
	}

	LocalDate getLastDigestOn() {
		return lastDigestOn;
	}

	Enrollment toEnrollment() {
		return new Enrollment(guildId, userId, Enrollment.Status.valueOf(status), consentVersion, Enrollment.DeliveryMode.valueOf(deliveryMode),
				digestTime, timezone, quietStart, quietEnd, maxImmediatePerHour, skipNativePings, dmAvailable, ageRestrictedOptIn);
	}
}
