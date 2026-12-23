package app.attention.events;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code source_event}: one row per message revision. Rows are written by {@link SourceEventRepository}'s native
 * inserts (idempotent, {@code on conflict do nothing}); the entity is read only.
 */
@Entity
@Table(name = "source_event")
class SourceEventEntity {

	@Id
	@Column(name = "event_id")
	private UUID eventId;

	@Column(name = "guild_id", nullable = false)
	private long guildId;

	@Column(name = "channel_id", nullable = false)
	private long channelId;

	@Column(name = "thread_id")
	private Long threadId;

	@Column(name = "message_id", nullable = false)
	private long messageId;

	@Column(name = "revision", nullable = false)
	private int revision;

	/** CREATE, EDIT or DELETE. */
	@Column(name = "op", nullable = false)
	private String op;

	/** LIVE, BACKFILL or SCHEDULED_EVENT. */
	@Column(name = "origin", nullable = false)
	private String origin;

	@Column(name = "author_id", nullable = false)
	private long authorId;

	@Column(name = "author_is_bot", nullable = false)
	private boolean authorIsBot;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "edited_at")
	private Instant editedAt;

	@org.hibernate.annotations.Generated
	@Column(name = "received_at", insertable = false, updatable = false)
	private Instant receivedAt;

	/** AES-256-GCM ciphertext of the normalized text; null once expired, deleted or never stored. */
	@Column(name = "content_enc")
	private byte[] contentEnc;

	/** Keyed hash of the normalized text (detects no-op edits and cross-posts). */
	@Column(name = "content_hash")
	private byte[] contentHash;

	@Column(name = "content_expires_at")
	private Instant contentExpiresAt;

	/** JSON text, stored as jsonb: {"users": [...], "roles": [...], "everyone": bool}. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "mentions", nullable = false)
	private String mentions;

	@Column(name = "reply_to_message_id")
	private Long replyToMessageId;

	@Column(name = "attachments", nullable = false)
	private int attachments;

	@Column(name = "embeds", nullable = false)
	private int embeds;

	/** Understanding results (JSON text, stored as jsonb); null until processed. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "signals")
	private String signals;

	@Column(name = "cluster_id")
	private UUID clusterId;

	@Column(name = "processed_at")
	private Instant processedAt;

	protected SourceEventEntity() {
	}

	UUID eventId() {
		return eventId;
	}

	long guildId() {
		return guildId;
	}

	long channelId() {
		return channelId;
	}

	Long threadId() {
		return threadId;
	}

	long messageId() {
		return messageId;
	}

	int revision() {
		return revision;
	}

	String op() {
		return op;
	}

	String origin() {
		return origin;
	}

	long authorId() {
		return authorId;
	}

	OffsetDateTime createdAt() {
		return utc(createdAt);
	}

	OffsetDateTime editedAt() {
		return utc(editedAt);
	}

	OffsetDateTime receivedAt() {
		return utc(receivedAt);
	}

	byte[] contentEnc() {
		return contentEnc;
	}

	byte[] contentHash() {
		return contentHash;
	}

	String mentions() {
		return mentions;
	}

	private static OffsetDateTime utc(Instant at) {
		return at == null ? null : at.atOffset(ZoneOffset.UTC);
	}
}
