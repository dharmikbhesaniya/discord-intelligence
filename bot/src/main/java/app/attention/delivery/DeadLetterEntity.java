package app.attention.delivery;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code dead_letter}: work that failed for good (V-DLV-07). Ids and error codes only, never message content. */
@Entity
@Table(name = "dead_letter")
class DeadLetterEntity {

	/** The stage of a dead DM. */
	static final String DELIVERY = "DELIVERY";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "stage", nullable = false)
	private String stage;

	@Column(name = "event_id")
	private UUID eventId;

	@Column(name = "delivery_id")
	private UUID deliveryId;

	@Column(name = "error_code")
	private String errorCode;

	@Column(name = "error_detail", insertable = false, updatable = false)
	private String errorDetail;

	@Column(name = "attempts", nullable = false)
	private int attempts;

	@Column(name = "first_failed_at", insertable = false, updatable = false)
	private Instant firstFailedAt;

	@Column(name = "last_failed_at", insertable = false, updatable = false)
	private Instant lastFailedAt;

	@Column(name = "resolved", insertable = false, updatable = false)
	private boolean resolved;

	protected DeadLetterEntity() {
	}

	DeadLetterEntity(String stage, UUID eventId, UUID deliveryId, String errorCode, int attempts) {
		this.stage = stage;
		this.eventId = eventId;
		this.deliveryId = deliveryId;
		this.errorCode = errorCode;
		this.attempts = attempts;
	}
}
