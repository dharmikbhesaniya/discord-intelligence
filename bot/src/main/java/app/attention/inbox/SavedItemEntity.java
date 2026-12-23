package app.attention.inbox;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code saved_item} (DEV-29): a reference to a message a member saved; never its text. */
@Entity
@Table(name = "saved_item")
@IdClass(SavedItemEntity.Key.class)
class SavedItemEntity {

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

	@Column(name = "saved_at", insertable = false, updatable = false)
	private Instant savedAt;

	protected SavedItemEntity() {
	}

	Long getGuildId() {
		return guildId;
	}

	Long getMessageId() {
		return messageId;
	}
}
