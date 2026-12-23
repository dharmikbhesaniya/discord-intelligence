package app.attention.events;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table {@code source_event}. Every query is a constant; values are bound parameters. Native SQL is kept where the
 * statement relies on PostgreSQL: idempotent inserts ({@code on conflict ... returning}), jsonb, interval arithmetic
 * and set-based updates whose result decides who won a race.
 */
interface SourceEventRepository extends JpaRepository<SourceEventEntity, UUID> {

	/** V-ING-07: a replayed revision is not inserted again. @return the new event id, or empty if it already existed */
	@Transactional
	@Query(nativeQuery = true, value = """
			insert into source_event (guild_id, channel_id, thread_id, message_id, revision, op, origin, author_id,
			    author_is_bot, created_at, edited_at, content_enc, content_hash, content_expires_at, mentions,
			    reply_to_message_id, attachments, embeds)
			values (:guildId, :channelId, :threadId, :messageId, :revision, :op, :origin, :authorId, :authorIsBot, :createdAt,
			    :editedAt, :contentEnc, :contentHash, :contentExpiresAt, cast(:mentions as jsonb), :replyToMessageId, :attachments,
			    :embeds)
			on conflict (message_id, revision) do nothing
			returning event_id""")
	Optional<UUID> insertRevision(@Param("guildId") long guildId, @Param("channelId") long channelId, @Param("threadId") Long threadId,
			@Param("messageId") long messageId, @Param("revision") int revision, @Param("op") String op, @Param("origin") String origin,
			@Param("authorId") long authorId, @Param("authorIsBot") boolean authorIsBot, @Param("createdAt") OffsetDateTime createdAt,
			@Param("editedAt") OffsetDateTime editedAt, @Param("contentEnc") byte[] contentEnc, @Param("contentHash") byte[] contentHash,
			@Param("contentExpiresAt") OffsetDateTime contentExpiresAt, @Param("mentions") String mentions,
			@Param("replyToMessageId") Long replyToMessageId, @Param("attachments") int attachments, @Param("embeds") int embeds);

	/** F6: a DELETE revision copied from the given one, without text or mentions. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into source_event (guild_id, channel_id, thread_id, message_id, revision, op, origin, author_id,
			    author_is_bot, created_at, mentions, reply_to_message_id)
			select guild_id, channel_id, thread_id, message_id, revision + 1, 'DELETE', origin, author_id,
			    author_is_bot, created_at, '{}', null
			from source_event where message_id = :messageId and revision = :revision
			on conflict (message_id, revision) do nothing""")
	void insertDeleteRevision(@Param("messageId") long messageId, @Param("revision") int revision);

	/** F6: wipe the text of every revision of a message. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update SourceEventEntity s set s.contentEnc = null, s.contentExpiresAt = null where s.messageId = :messageId")
	void wipeText(@Param("messageId") long messageId);

	/** The newest revision of a message (a DELETE revision if it was deleted). */
	Optional<SourceEventEntity> findFirstByMessageIdOrderByRevisionDesc(long messageId);

	boolean existsByMessageIdAndContentHashIsNotNullAndContentEncIsNotNull(long messageId);

	boolean existsByMessageId(long messageId);

	boolean existsByMessageIdAndOp(long messageId, String op);

	@Query("select s.guildId from SourceEventEntity s where s.messageId = :messageId limit 1")
	Optional<Long> guildOf(@Param("messageId") long messageId);

	@Query("select s.revision from SourceEventEntity s where s.eventId = :eventId")
	Optional<Integer> revisionOf(@Param("eventId") UUID eventId);

	@Query("select max(s.revision) from SourceEventEntity s where s.messageId = :messageId")
	Optional<Integer> maxRevision(@Param("messageId") long messageId);

	/** Newest message journaled directly in a channel (not in its threads). */
	@Query("select max(s.messageId) from SourceEventEntity s where s.channelId = :channelId and s.threadId is null")
	Optional<Long> lastMessageId(@Param("channelId") long channelId);

	@Query("select s.contentEnc from SourceEventEntity s where s.eventId = :eventId and s.contentEnc is not null")
	Optional<byte[]> contentOf(@Param("eventId") UUID eventId);

	/** Whole messages whose newest revision is older than the retention period. @return rows deleted */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			delete from source_event where message_id in (
			    select message_id from source_event where guild_id = :guildId group by message_id
			    having max(received_at) < now() - make_interval(days => :retentionDays))""")
	int deleteOlderThan(@Param("guildId") long guildId, @Param("retentionDays") int retentionDays);

	/** V-PRIV-02. @return revisions cleared */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = "update source_event set content_enc = null where content_enc is not null and content_expires_at <= now()")
	int purgeExpiredContent();

	@Query("select s.eventId from SourceEventEntity s where s.processedAt is null order by s.receivedAt")
	List<UUID> unprocessed(Pageable page);

	/**
	 * Records understanding results only if nobody processed this revision yet, in one statement.
	 *
	 * @return 1 if this worker won, 0 if another worker already processed it
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update source_event set processed_at = now(), signals = cast(:signals as jsonb), cluster_id = :clusterId
			where event_id = :eventId and processed_at is null""")
	int markProcessed(@Param("eventId") UUID eventId, @Param("signals") String signals, @Param("clusterId") UUID clusterId);

	long countByProcessedAtIsNull();

	/** Expired text still stored after the purge's grace period (V-PRIV-02, must stay ~0). */
	@Query(nativeQuery = true, value = """
			select count(*) from source_event where content_enc is not null and content_expires_at <= now() - interval '15 minutes'""")
	long expiredTextPending();

	/** Urgency and event type recorded for the newest earlier processed revision of a message. */
	@Query(nativeQuery = true, value = """
			select cast(signals->>'urgency' as float8) as "urgency", signals->>'eventType' as "eventType" from source_event
			where message_id = :messageId and revision < :revision and signals is not null order by revision desc limit 1""")
	Optional<PreviousSignals> previousSignals(@Param("messageId") long messageId, @Param("revision") int revision);

	interface PreviousSignals {

		Double getUrgency();

		String getEventType();
	}

	/** DEV-26: the newest non-deleted revision of each message in a cluster, oldest message first. */
	@Query(nativeQuery = true, value = """
			select s.event_id from source_event s
			where s.cluster_id = :clusterId and s.op <> 'DELETE'
			  and not exists (select 1 from source_event n where n.message_id = s.message_id and n.revision > s.revision)
			order by s.created_at, s.message_id""")
	List<UUID> clusterEventIds(@Param("clusterId") UUID clusterId);
}
