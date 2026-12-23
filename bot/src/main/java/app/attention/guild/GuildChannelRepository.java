package app.attention.guild;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code guild_channel_policy}. Every query is a constant; values are bound parameters. */
interface GuildChannelRepository extends JpaRepository<GuildChannelEntity, GuildChannelEntity.Key> {

	List<GuildChannelEntity> findByGuildIdAndMode(long guildId, String mode);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from GuildChannelEntity c where c.guildId = :guildId and c.mode = :mode")
	void deleteList(@Param("guildId") long guildId, @Param("mode") String mode);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from GuildChannelEntity c where c.guildId = :guildId and c.channelId = :channelId")
	void deleteChannel(@Param("guildId") long guildId, @Param("channelId") long channelId);
}
