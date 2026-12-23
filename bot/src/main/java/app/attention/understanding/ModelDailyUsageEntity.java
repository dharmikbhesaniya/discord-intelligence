package app.attention.understanding;

import java.io.Serializable;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Table {@code model_daily_usage} (DEV-18): AI calls made on one UTC day, per job, per server (guild 0 = all servers). */
@Entity
@Table(name = "model_daily_usage")
@IdClass(ModelDailyUsageEntity.Key.class)
class ModelDailyUsageEntity {

	record Key(LocalDate day, String quota, Long guildId) implements Serializable {
		Key() {
			this(null, null, null);
		}
	}

	@Id
	@Column(name = "day")
	private LocalDate day;

	/** A {@link ModelGate.Quota} name. */
	@Id
	@Column(name = "quota", length = 16)
	private String quota;

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Column(name = "used", nullable = false)
	private int used;

	protected ModelDailyUsageEntity() {
	}
}
