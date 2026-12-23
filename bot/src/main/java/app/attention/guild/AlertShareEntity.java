package app.attention.guild;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code guild_alert_share} (P64): urgent alerts from a channel are shared with a role, as summaries. */
@Entity
@Table(name = "guild_alert_share")
@IdClass(AlertShareEntity.Key.class)
class AlertShareEntity {

	record Key(Long guildId, Long channelId, Long roleId) implements Serializable {
		Key() {
			this(null, null, null);
		}
	}

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Id
	@Column(name = "channel_id")
	private Long channelId;

	@Id
	@Column(name = "role_id")
	private Long roleId;

	@Column(name = "created_by", nullable = false)
	private Long createdBy;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	protected AlertShareEntity() {
	}

	Long getChannelId() {
		return channelId;
	}

	Long getRoleId() {
		return roleId;
	}
}
