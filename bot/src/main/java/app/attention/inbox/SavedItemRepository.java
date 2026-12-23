package app.attention.inbox;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code saved_item}. Every query is a constant; values are bound parameters. */
interface SavedItemRepository extends JpaRepository<SavedItemEntity, SavedItemEntity.Key> {

	long countByGuildIdAndUserId(long guildId, long userId);

	List<SavedItemEntity> findByUserId(long userId);

	/** The member's saved messages in one server, newest saved first. */
	@Query("select s.messageId from SavedItemEntity s where s.guildId = :guildId and s.userId = :userId order by s.savedAt desc")
	List<Long> messageIdsNewestFirst(@Param("guildId") long guildId, @Param("userId") long userId, Pageable page);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into saved_item (guild_id, user_id, message_id) values (:guildId, :userId, :messageId)
			on conflict do nothing""")
	void insertIfAbsent(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from SavedItemEntity s where s.guildId = :guildId and s.userId = :userId and s.messageId = :messageId")
	int deleteItem(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from SavedItemEntity s where s.guildId = :guildId and s.userId = :userId")
	void deleteMember(@Param("guildId") long guildId, @Param("userId") long userId);

	/** Saved items whose message the bot no longer has ({@code source_event} belongs to the events module). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			delete from saved_item s
			where not exists (select 1 from source_event e where e.message_id = s.message_id and e.op <> 'DELETE')""")
	void deleteWhereMessageGone();
}
