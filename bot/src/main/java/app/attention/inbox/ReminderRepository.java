package app.attention.inbox;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code reminder}. Every query is a constant; values are bound parameters. */
interface ReminderRepository extends JpaRepository<ReminderEntity, ReminderEntity.Key> {

	List<ReminderEntity> findByUserIdAndStatusOrderByRemindAt(long userId, String status);

	/** Pending reminders due at {@code now}, soonest first. */
	@Query("select r from ReminderEntity r where r.status = 'PENDING' and r.remindAt <= :now order by r.remindAt")
	List<ReminderEntity> due(@Param("now") Instant now, Pageable page);

	/** Sets (or moves) the member's reminder for this message; a finished one becomes pending again. */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into reminder (guild_id, user_id, message_id, remind_at) values (:guildId, :userId, :messageId, :remindAt)
			on conflict (guild_id, user_id, message_id) do update set remind_at = excluded.remind_at, status = 'PENDING', reason = null""")
	void upsertPending(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId,
			@Param("remindAt") Instant remindAt);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			delete from ReminderEntity r
			where r.guildId = :guildId and r.userId = :userId and r.messageId = :messageId and r.status = 'PENDING'""")
	int deletePending(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update ReminderEntity r set r.remindAt = :remindAt
			where r.guildId = :guildId and r.userId = :userId and r.messageId = :messageId""")
	void moveTo(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId,
			@Param("remindAt") Instant remindAt);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update ReminderEntity r set r.status = :status, r.reason = :reason
			where r.guildId = :guildId and r.userId = :userId and r.messageId = :messageId""")
	void finish(@Param("guildId") long guildId, @Param("userId") long userId, @Param("messageId") long messageId,
			@Param("status") String status, @Param("reason") String reason);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from ReminderEntity r where r.guildId = :guildId and r.userId = :userId")
	void deleteMember(@Param("guildId") long guildId, @Param("userId") long userId);
}
