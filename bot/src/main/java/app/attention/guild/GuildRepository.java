package app.attention.guild;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code guild}. Every query is a constant; values are bound parameters. */
interface GuildRepository extends JpaRepository<GuildEntity, Long> {

	/** @return rows changed: 0 if the server was already active under this name */
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into guild (guild_id, name, status) values (:guildId, :name, 'ACTIVE')
			on conflict (guild_id) do update set name = excluded.name, status = 'ACTIVE', removed_at = null
			where guild.status <> 'ACTIVE' or guild.name <> excluded.name""")
	int upsertActive(@Param("guildId") long guildId, @Param("name") String name);

	@Modifying
	@Query("update GuildEntity g set g.status = 'REMOVED', g.removedAt = CURRENT_TIMESTAMP where g.guildId = :guildId and g.status = 'ACTIVE'")
	int markRemoved(@Param("guildId") long guildId);

	@Query("select g.guildId from GuildEntity g where g.status = 'ACTIVE'")
	List<Long> activeGuildIds();

	/** Removed servers whose retention period is over. */
	@Query(nativeQuery = true, value = """
			select g.guild_id from guild g join guild_policy p using (guild_id)
			where g.status = 'REMOVED' and g.removed_at + make_interval(days => p.retention_days) <= now()""")
	List<Long> removedPastRetention();

	/** Deletes the server; every table keyed by it cascades in the database. */
	@Modifying
	@Query(nativeQuery = true, value = "delete from guild where guild_id = :guildId")
	void deleteCascading(@Param("guildId") long guildId);

	/** Dead letters whose message is gone (removed by a server purge). */
	@Modifying
	@Query(nativeQuery = true, value = """
			delete from dead_letter d where d.event_id is not null
			and not exists (select 1 from source_event s where s.event_id = d.event_id)""")
	void deleteOrphanDeadLetters();
}
