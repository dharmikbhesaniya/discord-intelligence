package app.attention.attention;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code decision}: one row per member and message revision (V-DEC-01). Rows are written by
 * {@link DecisionRepository}'s native statements (idempotent insert, guarded updates); the entity is read only.
 */
@Entity
@Table(name = "decision")
class DecisionEntity {

	@Id
	@Column(name = "decision_id")
	private UUID decisionId;

	@Column(name = "event_id", nullable = false)
	private UUID eventId;

	@Column(name = "guild_id", nullable = false)
	private long guildId;

	@Column(name = "user_id", nullable = false)
	private long userId;

	@Column(name = "cluster_id")
	private UUID clusterId;

	/** SUPPRESS, INBOX, DIGEST or IMMEDIATE. */
	@Column(name = "outcome", nullable = false)
	private String outcome;

	@Column(name = "score", nullable = false)
	private BigDecimal score;

	/** JSON text, stored as jsonb: the score's inputs (R, U, A, X, C, event_type, ...). */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "components", nullable = false)
	private String components;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "reason_codes", nullable = false)
	private String[] reasonCodes;

	@Column(name = "policy_version", nullable = false)
	private int policyVersion;

	@Column(name = "model_version", nullable = false)
	private String modelVersion;

	@org.hibernate.annotations.Generated
	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "digested_at")
	private Instant digestedAt;

	protected DecisionEntity() {
	}

	/** The domain view; {@code components} is this row's parsed JSON. */
	DecisionView toView(Map<String, Object> parsedComponents) {
		return new DecisionView(decisionId, eventId, guildId, userId, outcome, score, parsedComponents, Arrays.asList(reasonCodes),
				policyVersion, modelVersion, createdAt.atOffset(ZoneOffset.UTC));
	}

	String components() {
		return components;
	}
}
