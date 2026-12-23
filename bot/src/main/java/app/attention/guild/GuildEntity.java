package app.attention.guild;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code guild}: a server the bot is (or was) installed in. */
@Entity
@Table(name = "guild")
class GuildEntity {

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Column(name = "name", nullable = false)
	private String name;

	/** ACTIVE or REMOVED. */
	@Column(name = "status", nullable = false)
	private String status;

	@Column(name = "installed_at", insertable = false, updatable = false)
	private Instant installedAt;

	@Column(name = "removed_at")
	private Instant removedAt;

	protected GuildEntity() {
	}

	Long getGuildId() {
		return guildId;
	}

	String getName() {
		return name;
	}

	String getStatus() {
		return status;
	}
}
