package app.attention.delivery;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Table {@code delivery_outbox}: one queued DM per decision (blueprint §6.8). Rows are written by
 * {@link DeliveryOutboxRepository}'s statements (idempotent insert, atomic claims, guarded status changes); the entity is
 * read only.
 */
@Entity
@Table(name = "delivery_outbox")
class DeliveryOutboxEntity {

	@Id
	@Column(name = "delivery_id")
	private UUID deliveryId;

	@Column(name = "decision_id", nullable = false)
	private UUID decisionId;

	@Column(name = "guild_id", nullable = false)
	private long guildId;

	@Column(name = "user_id", nullable = false)
	private long userId;

	/** DM, UPDATE or SHARED. */
	@Column(name = "kind", nullable = false)
	private String kind;

	@Column(name = "priority", nullable = false)
	private short priority;

	/** PENDING, SENDING, SENT, CANCELLED, FAILED_DM_CLOSED or DEAD. */
	@Column(name = "status", nullable = false)
	private String status;

	/** V-DLV-01: hash of event revision and member. */
	@Column(name = "idempotency_key", nullable = false)
	private byte[] idempotencyKey;

	@Column(name = "attempts", nullable = false)
	private int attempts;

	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	@Column(name = "discord_message_id")
	private Long discordMessageId;

	@Column(name = "last_error")
	private String lastError;

	@org.hibernate.annotations.Generated
	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "sent_at")
	private Instant sentAt;

	/** P59: the delivery whose DM carried this one. */
	@Column(name = "combined_into")
	private UUID combinedInto;

	protected DeliveryOutboxEntity() {
	}

	DeliveryService.DeliveryStatus toStatus() {
		return new DeliveryService.DeliveryStatus(status, lastError, combinedInto != null);
	}
}
