package app.attention.profile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Table {@code attention_rule}: one rule of a member's profile. List rules hold one row per (kind, action); a custom rule,
 * an own kind or a temporary interest is one row each.
 */
@Entity
@Table(name = "attention_rule")
class AttentionRuleEntity {

	/** A member's custom rule (P62). */
	static final String COMPOSITE = "COMPOSITE";
	/** A member's own kind of message (P67). */
	static final String CUSTOM_KIND = "CUSTOM_KIND";
	/** A topic or keyword followed for a few days (DEV-28). */
	static final String TEMPORARY = "TEMPORARY";
	static final String BOOST = "BOOST";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "rule_id")
	private UUID ruleId;

	@Column(name = "guild_id", nullable = false)
	private Long guildId;

	/** null = server default rule. */
	@Column(name = "user_id")
	private Long userId;

	@Column(name = "kind", nullable = false)
	private String kind;

	/** JSON text, stored as jsonb. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "condition", nullable = false)
	private String condition;

	@Column(name = "action", nullable = false)
	private String action;

	@Column(name = "weight", precision = 3, scale = 2)
	private BigDecimal weight;

	@Column(name = "priority", insertable = false, updatable = false)
	private Integer priority;

	@Column(name = "enabled", insertable = false, updatable = false)
	private Boolean enabled;

	@Column(name = "version", insertable = false, updatable = false)
	private Integer version;

	@Column(name = "source", insertable = false, updatable = false)
	private String source;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", insertable = false)
	private Instant updatedAt;

	@Column(name = "snoozed_until")
	private Instant snoozedUntil;

	@Column(name = "expires_at")
	private Instant expiresAt;

	protected AttentionRuleEntity() {
	}

	/** A new member rule; {@code weight} null = none (NEVER and ALWAYS rules). */
	AttentionRuleEntity(long guildId, long userId, String kind, String condition, String action, Double weight) {
		this.guildId = guildId;
		this.userId = userId;
		this.kind = kind;
		this.condition = condition;
		this.action = action;
		this.weight = weight == null ? null : BigDecimal.valueOf(weight);
	}

	UUID getRuleId() {
		return ruleId;
	}

	String getCondition() {
		return condition;
	}

	Instant getSnoozedUntil() {
		return snoozedUntil;
	}

	Instant getExpiresAt() {
		return expiresAt;
	}
}
