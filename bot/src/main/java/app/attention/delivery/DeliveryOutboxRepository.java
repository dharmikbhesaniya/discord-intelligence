package app.attention.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table {@code delivery_outbox}, plus the dispatcher's reads (and one guarded update) of decisions, clusters and the
 * journal, which belong to other modules. Every query is a constant; values are bound parameters.
 *
 * <p>Native SQL is kept where the semantics depend on PostgreSQL: claims are one {@code update ... where delivery_id in
 * (select ... for update skip locked) returning ...} statement, so parallel dispatchers never take the same row and never
 * read-then-write; inserts are idempotent ({@code on conflict do nothing}); times use {@code now()} and interval
 * arithmetic in the database. Each write runs in its own transaction unless the caller already has one.
 */
interface DeliveryOutboxRepository extends JpaRepository<DeliveryOutboxEntity, UUID> {

	/** A claimed delivery with what sending it needs from its decision and cluster. */
	interface ClaimRow {

		UUID getDeliveryId();

		UUID getDecisionId();

		Long getGuildId();

		Long getUserId();

		Integer getAttempts();

		String getKind();

		UUID getEventId();

		/** The decision's reason codes, comma-separated. */
		String getReasons();

		String getEventType();

		Boolean getClusterResolved();
	}

	/**
	 * Claims the next ready delivery (priority order) and counts an attempt. P59: a member who is being sent to right now
	 * is skipped; their worker takes these rows along.
	 */
	@Transactional
	@Query(nativeQuery = true, value = """
			update delivery_outbox o set status = 'SENDING', attempts = attempts + 1
			where delivery_id = (select delivery_id from delivery_outbox
			                     where status = 'PENDING' and next_attempt_at <= now()
			                       and not exists (select 1 from delivery_outbox x
			                                       where x.user_id = delivery_outbox.user_id
			                                         and x.status = 'SENDING')
			                     order by priority, created_at limit 1 for update skip locked)
			returning o.delivery_id as "deliveryId", o.decision_id as "decisionId", o.guild_id as "guildId", o.user_id as "userId",
			    o.attempts as "attempts", o.kind as "kind",
			    (select event_id from decision d where d.decision_id = o.decision_id) as "eventId",
			    (select array_to_string(reason_codes, ',') from decision d where d.decision_id = o.decision_id) as "reasons",
			    (select components->>'event_type' from decision d where d.decision_id = o.decision_id) as "eventType",
			    coalesce((select c.state = 'RESOLVED' from decision d join event_cluster c on c.cluster_id = d.cluster_id
			              where d.decision_id = o.decision_id), false) as "clusterResolved\"""")
	Optional<ClaimRow> claimNext();

	/** P59: a member's other queued DMs in this server, claimed without counting an attempt. */
	@Transactional
	@Query(nativeQuery = true, value = """
			update delivery_outbox o set status = 'SENDING'
			where delivery_id in (select delivery_id from delivery_outbox
			                      where status = 'PENDING' and user_id = :userId and guild_id = :guildId and delivery_id <> :deliveryId
			                      order by priority, created_at limit :max for update skip locked)
			returning o.delivery_id as "deliveryId", o.decision_id as "decisionId", o.guild_id as "guildId", o.user_id as "userId",
			    o.attempts as "attempts", o.kind as "kind",
			    (select event_id from decision d where d.decision_id = o.decision_id) as "eventId",
			    (select array_to_string(reason_codes, ',') from decision d where d.decision_id = o.decision_id) as "reasons",
			    (select components->>'event_type' from decision d where d.decision_id = o.decision_id) as "eventType",
			    coalesce((select c.state = 'RESOLVED' from decision d join event_cluster c on c.cluster_id = d.cluster_id
			              where d.decision_id = o.decision_id), false) as "clusterResolved\"""")
	List<ClaimRow> claimCompanions(@Param("userId") long userId, @Param("guildId") long guildId, @Param("deliveryId") UUID deliveryId,
			@Param("max") int max);

	/** Whether the claim is still held, and if so whether its cluster has been resolved since (empty: not held). */
	@Query(nativeQuery = true, value = """
			select coalesce(cl.state = 'RESOLVED', false)
			from delivery_outbox o join decision d using (decision_id)
			left join event_cluster cl on cl.cluster_id = d.cluster_id
			where o.delivery_id = :deliveryId and o.status = 'SENDING'""")
	Optional<Boolean> resolvedWhileClaimed(@Param("deliveryId") UUID deliveryId);

	/** DEV-22: an IMMEDIATE decision becomes a digest item because the member's delivery mode changed. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update decision set outcome = 'DIGEST', reason_codes = array_append(reason_codes, 'DELIVERY_MODE_DEFERRED')
			where decision_id = :decisionId and outcome = 'IMMEDIATE'""")
	void moveDecisionToDigest(@Param("decisionId") UUID decisionId);

	/** A critical decision: an incident or security alert at urgency 0.9 or more. */
	@Query(nativeQuery = true, value = """
			select coalesce(components->>'event_type' in ('INCIDENT', 'SECURITY_ALERT') and cast(components->>'U' as float8) >= 0.9, false)
			from decision where decision_id = :decisionId""")
	Optional<Boolean> isCritical(@Param("decisionId") UUID decisionId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update delivery_outbox set status = 'SENT', sent_at = now(), discord_message_id = :discordMessageId, last_error = null
			where delivery_id = :deliveryId""")
	void markSent(@Param("deliveryId") UUID deliveryId, @Param("discordMessageId") long discordMessageId);

	/** P59: a delivery that went out inside the carrier's DM. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update delivery_outbox set status = 'SENT', sent_at = now(), discord_message_id = :discordMessageId, last_error = null,
			    combined_into = :carrierId where delivery_id = :deliveryId""")
	void markSentWith(@Param("deliveryId") UUID deliveryId, @Param("discordMessageId") long discordMessageId,
			@Param("carrierId") UUID carrierId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update DeliveryOutboxEntity o set o.lastError = :error where o.deliveryId = :deliveryId")
	void recordError(@Param("deliveryId") UUID deliveryId, @Param("error") String error);

	/** A claimed row that didn't go out returns to the queue unchanged. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update DeliveryOutboxEntity o set o.status = 'PENDING' where o.deliveryId = :deliveryId and o.status = 'SENDING'")
	void release(@Param("deliveryId") UUID deliveryId);

	/** Ends a claim with a final status (only while this worker still holds it). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update DeliveryOutboxEntity o set o.status = :status, o.lastError = :reason where o.deliveryId = :deliveryId and o.status = 'SENDING'")
	void finish(@Param("deliveryId") UUID deliveryId, @Param("status") String status, @Param("reason") String reason);

	/** Back to the queue after a delay; {@code uncount} 1 gives back the attempt the claim counted. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update delivery_outbox set status = 'PENDING', next_attempt_at = now() + make_interval(secs => :seconds),
			    attempts = attempts - :uncount where delivery_id = :deliveryId and status = 'SENDING'""")
	void reschedule(@Param("deliveryId") UUID deliveryId, @Param("seconds") double seconds, @Param("uncount") int uncount);

	/** After a crash mid-send a row can be stuck in SENDING. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update DeliveryOutboxEntity o set o.status = 'PENDING' where o.status = 'SENDING'")
	void releaseAllSending();

	// ------------------------------------------------------------------ DeliveryService

	Optional<DeliveryOutboxEntity> findFirstByDecisionIdOrderByCreatedAtDesc(UUID decisionId);

	/** V-DLV-01: the same event revision is never queued twice for the same member. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into delivery_outbox (decision_id, guild_id, user_id, priority, status, idempotency_key, kind, next_attempt_at)
			values (:decisionId, :guildId, :userId, :priority, 'PENDING', :key, :kind, now() + make_interval(secs => :delaySeconds))
			on conflict (idempotency_key) do nothing""")
	void insertIfAbsent(@Param("decisionId") UUID decisionId, @Param("guildId") long guildId, @Param("userId") long userId,
			@Param("priority") int priority, @Param("key") byte[] key, @Param("kind") String kind, @Param("delaySeconds") double delaySeconds);

	/** F5: unsent DMs about other revisions of a message. @return how many were cancelled */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update delivery_outbox set status = 'CANCELLED', last_error = 'SUPERSEDED'
			where status = 'PENDING' and decision_id in (
			    select d.decision_id from decision d join source_event s using (event_id)
			    where s.message_id = :messageId and s.event_id <> :newEventId)""")
	int cancelSuperseded(@Param("messageId") long messageId, @Param("newEventId") UUID newEventId);

	/** F6: unsent DMs about any revision of a deleted message. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update delivery_outbox set status = 'CANCELLED', last_error = 'SOURCE_DELETED'
			where status = 'PENDING' and decision_id in (
			    select d.decision_id from decision d join source_event s using (event_id) where s.message_id = :messageId)""")
	void cancelForDeletedMessage(@Param("messageId") long messageId);

	@Query(nativeQuery = true, value = """
			select o.user_id from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
			where s.message_id = :messageId and o.status = 'SENT'""")
	List<Long> notifiedAbout(@Param("messageId") long messageId);

	// ------------------------------------------------------------------ BacklogMetrics

	interface Backlog {

		Long getPending();

		Long getOldestPendingSeconds();

		Long getDead();
	}

	@Query(nativeQuery = true, value = """
			select count(*) filter (where status = 'PENDING') as "pending",
			       cast(coalesce(extract(epoch from now() - min(created_at) filter (where status = 'PENDING')), 0) as bigint) as "oldestPendingSeconds",
			       count(*) filter (where status = 'DEAD') as "dead"
			from delivery_outbox""")
	Backlog backlog();
}
