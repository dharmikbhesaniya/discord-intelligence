package app.attention.understanding;

import java.time.LocalDate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code model_daily_usage}. Every query is a constant; values are bound parameters. */
interface ModelDailyUsageRepository extends JpaRepository<ModelDailyUsageEntity, ModelDailyUsageEntity.Key> {

	/**
	 * Adds one unless the count is already at {@code limit}, in one statement, so two bot instances can't both pass.
	 *
	 * @return 1 if taken, 0 if the limit was reached
	 */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into model_daily_usage (day, quota, guild_id, used) values (:day, :quota, :guildId, 1)
			on conflict (day, quota, guild_id) do update set used = model_daily_usage.used + 1
			where model_daily_usage.used < :limit""")
	int incrementBelow(@Param("day") LocalDate day, @Param("quota") String quota, @Param("guildId") long guildId,
			@Param("limit") int limit);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update ModelDailyUsageEntity u set u.used = u.used - 1
			where u.day = :day and u.quota = :quota and u.guildId = :guildId and u.used > 0""")
	void decrement(@Param("day") LocalDate day, @Param("quota") String quota, @Param("guildId") long guildId);
}
