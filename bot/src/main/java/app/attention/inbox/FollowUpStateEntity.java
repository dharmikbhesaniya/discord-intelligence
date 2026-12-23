package app.attention.inbox;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code follow_up_state} (DEV-26): a member's own Done or Dismissed mark on a follow-up (Open has no row). */
@Entity
@Table(name = "follow_up_state")
@IdClass(FollowUpStateEntity.Key.class)
class FollowUpStateEntity {

	record Key(Long guildId, Long userId, Long messageId) implements Serializable {
		Key() {
			this(null, null, null);
		}
	}

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Id
	@Column(name = "message_id")
	private Long messageId;

	/** DONE or DISMISSED. */
	@Column(name = "state", nullable = false)
	private String state;

	@Column(name = "updated_at", insertable = false, updatable = false)
	private Instant updatedAt;

	protected FollowUpStateEntity() {
	}

	Long getMessageId() {
		return messageId;
	}

	String getState() {
		return state;
	}
}
