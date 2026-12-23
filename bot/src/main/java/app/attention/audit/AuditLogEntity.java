package app.attention.audit;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Table {@code audit_log}: one row per configuration change (ids and counts only, never message text). */
@Entity
@Table(name = "audit_log")
class AuditLogEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "guild_id")
	private Long guildId;

	@Column(name = "actor_id")
	private Long actorId;

	@Column(name = "action", nullable = false)
	private String action;

	/** JSON text, stored as jsonb. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "details", nullable = false)
	private String details;

	@org.hibernate.annotations.Generated
	@Column(name = "at", insertable = false, updatable = false)
	private Instant at;

	protected AuditLogEntity() {
	}

	AuditLogEntity(long guildId, long actorId, String action, String details) {
		this.guildId = guildId;
		this.actorId = actorId;
		this.action = action;
		this.details = details;
	}

	AuditLog.Entry toEntry() {
		return new AuditLog.Entry(id, guildId, actorId, action, details, at.atOffset(java.time.ZoneOffset.UTC));
	}
}
