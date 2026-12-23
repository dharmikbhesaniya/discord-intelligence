package app.attention.inbox;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code reminder} (DEV-28): one reminder per member and message, asked for by the member. */
@Entity
@Table(name = "reminder")
@IdClass(ReminderEntity.Key.class)
class ReminderEntity {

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

	@Column(name = "remind_at", nullable = false)
	private Instant remindAt;

	/** PENDING, SENT, CANCELLED or INBOX. */
	@Column(name = "status", nullable = false)
	private String status;

	@Column(name = "reason")
	private String reason;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	protected ReminderEntity() {
	}

	Long getGuildId() {
		return guildId;
	}

	Long getUserId() {
		return userId;
	}

	Long getMessageId() {
		return messageId;
	}

	ReminderService.Reminder toReminder() {
		return new ReminderService.Reminder(guildId, messageId, remindAt, status);
	}
}
