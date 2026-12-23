package app.attention.inbox;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code follow_up_state}. Every query is a constant; values are bound parameters. */
interface FollowUpStateRepository extends JpaRepository<FollowUpStateEntity, FollowUpStateEntity.Key> {

	List<FollowUpStateEntity> findByGuildIdAndUserId(long guildId, long userId);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into follow_up_state (guild_id, user_id, message_id, state) values (:guildId, :userId, :messageId, :state)
			on conflict (guild_id, user_id, message_id) do update set state = excluded.state, updated_at = now()""")
	void upsert(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId,
			@Param("state") String state);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from FollowUpStateEntity f where f.guildId = :guildId and f.userId = :userId and f.messageId = :messageId")
	void deleteMark(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from FollowUpStateEntity f where f.guildId = :guildId and f.userId = :userId")
	void deleteMember(@Param("guildId") long guildId, @Param("userId") long userId);
}
