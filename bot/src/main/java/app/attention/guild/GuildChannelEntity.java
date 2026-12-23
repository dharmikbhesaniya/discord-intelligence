package app.attention.guild;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code guild_channel_policy}: a channel on the server's included (INCLUDE) or skipped (EXCLUDE) list. */
@Entity
@Table(name = "guild_channel_policy")
@IdClass(GuildChannelEntity.Key.class)
class GuildChannelEntity {

	record Key(Long guildId, Long channelId) implements Serializable {
		Key() {
			this(null, null);
		}
	}

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Id
	@Column(name = "channel_id")
	private Long channelId;

	@Column(name = "mode", nullable = false)
	private String mode;

	protected GuildChannelEntity() {
	}

	GuildChannelEntity(long guildId, long channelId, String mode) {
		this.guildId = guildId;
		this.channelId = channelId;
		this.mode = mode;
	}

	Long getChannelId() {
		return channelId;
	}
}
