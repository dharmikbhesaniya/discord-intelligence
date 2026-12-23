package app.attention.guild;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code guild_alert_share}. Every query is a constant; values are bound parameters. */
interface AlertShareRepository extends JpaRepository<AlertShareEntity, AlertShareEntity.Key> {

	long countByGuildId(long guildId);

	List<AlertShareEntity> findByGuildIdOrderByCreatedAt(long guildId);

	List<AlertShareEntity> findByGuildIdAndChannelId(long guildId, long channelId);

	/** @return 1 if added, 0 if the rule already existed */
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into guild_alert_share (guild_id, channel_id, role_id, created_by) values (:guildId, :channelId, :roleId, :actorId)
			on conflict do nothing""")
	int insertIfAbsent(@Param("guildId") long guildId, @Param("channelId") long channelId, @Param("roleId") long roleId,
			@Param("actorId") long actorId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AlertShareEntity s where s.guildId = :guildId and s.channelId = :channelId and s.roleId = :roleId")
	int deleteRule(@Param("guildId") long guildId, @Param("channelId") long channelId, @Param("roleId") long roleId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AlertShareEntity s where s.guildId = :guildId and s.channelId = :channelId")
	void deleteChannel(@Param("guildId") long guildId, @Param("channelId") long channelId);
}
