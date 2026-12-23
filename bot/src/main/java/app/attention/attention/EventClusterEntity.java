package app.attention.attention;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code event_cluster}: messages about the same thing (blueprint §6.4). Rows are written by
 * {@link EventClusterRepository}'s native statements under a row lock; the entity is read only.
 */
@Entity
@Table(name = "event_cluster")
class EventClusterEntity {

	@Id
	@Column(name = "cluster_id")
	private UUID clusterId;

	@Column(name = "guild_id", nullable = false)
	private long guildId;

	@Column(name = "channel_id", nullable = false)
	private long channelId;

	@Column(name = "thread_id")
	private Long threadId;

	@Column(name = "fingerprint", nullable = false)
	private byte[] fingerprint;

	@Column(name = "event_type", nullable = false)
	private String eventType;

	/** OPEN, ESCALATED or RESOLVED. */
	@Column(name = "state", nullable = false)
	private String state;

	@Column(name = "max_urgency", nullable = false)
	private BigDecimal maxUrgency;

	@org.hibernate.annotations.Generated
	@Column(name = "first_seen", insertable = false, updatable = false)
	private Instant firstSeen;

	@Column(name = "last_seen", insertable = false)
	private Instant lastSeen;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "entities", nullable = false)
	private String[] entities;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "deniers", nullable = false)
	private Long[] deniers;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	protected EventClusterEntity() {
	}

	DecisionQueries.ClusterView toView() {
		return new DecisionQueries.ClusterView(clusterId, guildId, eventType, state, firstSeen.atOffset(ZoneOffset.UTC),
				resolvedAt == null ? null : resolvedAt.atOffset(ZoneOffset.UTC));
	}
}
