package app.attention.inbox;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Table {@code feedback} (F8): one verdict per decision, latest wins (V-FB-02). */
@Entity
@Table(name = "feedback")
class FeedbackEntity {

	@Id
	@Column(name = "decision_id")
	private UUID decisionId;

	@Column(name = "guild_id", nullable = false)
	private Long guildId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** USEFUL or NOT_USEFUL. */
	@Column(name = "verdict", nullable = false)
	private String verdict;

	/** A {@link FeedbackService.Reason} name, or null. */
	@Column(name = "reason")
	private String reason;

	@Column(name = "suggestion_applied", nullable = false)
	private boolean suggestionApplied;

	/** DEV-15: the exact reverse of the applied suggestion, as JSON text stored as jsonb. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "undo")
	private String undo;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", insertable = false)
	private Instant updatedAt;

	protected FeedbackEntity() {
	}
}
