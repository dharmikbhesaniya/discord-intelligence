package app.attention.attention;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table {@code decision}, plus the decision stage's reads of the journal and the outbox (scalars only; those tables
 * belong to the events and delivery modules). Every query is a constant; values are bound parameters. Native SQL is
 * kept for idempotent inserts ({@code on conflict ... returning}), jsonb and text[] values, interval arithmetic and
 * guarded single-statement updates.
 */
interface DecisionRepository extends JpaRepository<DecisionEntity, UUID> {

	/** V-DEC-01: one decision per member and revision. @return the new decision id, or empty if it already existed */
	@Transactional
	@Query(nativeQuery = true, value = """
			insert into decision (event_id, guild_id, user_id, cluster_id, outcome, score, components, reason_codes, policy_version, model_version)
			values (:eventId, :guildId, :userId, :clusterId, :outcome, :score, cast(:components as jsonb), cast(:reasons as text[]),
			    :policyVersion, :modelVersion)
			on conflict (event_id, user_id) do nothing returning decision_id""")
	Optional<UUID> insertIfAbsent(@Param("eventId") UUID eventId, @Param("guildId") long guildId, @Param("userId") long userId,
			@Param("clusterId") UUID clusterId, @Param("outcome") String outcome, @Param("score") BigDecimal score,
			@Param("components") String components, @Param("reasons") String[] reasons, @Param("policyVersion") int policyVersion,
			@Param("modelVersion") String modelVersion);

	/**
	 * P69: settles a member held while Jev judged a close call, only if it is still held and not yet in a digest. When Jev's
	 * answer was used, a rule-based model version gains "+jev".
	 *
	 * @return 1 if settled here, 0 if it was settled or digested already
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update decision set outcome = :outcome, score = :score, reason_codes = cast(:reasons as text[]),
			       components = cast(:components as jsonb),
			       model_version = case when :jevUsed and model_version not like 'model:%' and model_version not like '%+jev'
			                            then model_version || '+jev' else model_version end
			where decision_id = :decisionId and 'AI_CLOSE_CALL_PENDING' = any(reason_codes) and digested_at is null""")
	int settleCloseCall(@Param("decisionId") UUID decisionId, @Param("outcome") String outcome, @Param("score") BigDecimal score,
			@Param("reasons") String[] reasons, @Param("components") String components, @Param("jevUsed") boolean jevUsed);

	/** The member's decision about the newest revision of a message. */
	@Query(nativeQuery = true, value = """
			select d.* from decision d join source_event s on s.event_id = d.event_id
			where d.user_id = :userId and s.message_id = :messageId order by s.revision desc limit 1""")
	Optional<DecisionEntity> latestFor(@Param("userId") long userId, @Param("messageId") long messageId);

	/** Inbox: the member's non-suppressed decisions in a server, newest first. */
	@Query(nativeQuery = true, value = """
			select * from decision where guild_id = :guildId and user_id = :userId and outcome <> 'SUPPRESS'
			and created_at > now() - make_interval(days => :days) order by created_at desc limit :limit offset :offset""")
	List<DecisionEntity> recent(@Param("guildId") long guildId, @Param("userId") long userId, @Param("days") int days,
			@Param("limit") int limit, @Param("offset") int offset);

	/** DEV-26: like {@link #recent}, plus decisions not shown because Discord already pinged the member. */
	@Query(nativeQuery = true, value = """
			select * from decision where guild_id = :guildId and user_id = :userId
			and (outcome <> 'SUPPRESS' or 'NATIVE_PING_DUPLICATE' = any(reason_codes))
			and created_at > now() - make_interval(days => :days) order by created_at desc limit :limit offset :offset""")
	List<DecisionEntity> recentForFollowUps(@Param("guildId") long guildId, @Param("userId") long userId, @Param("days") int days,
			@Param("limit") int limit, @Param("offset") int offset);

	/**
	 * Digest: DIGEST decisions not yet in a digest. DEV-16: a member held while Jev judges a close call isn't a digest item
	 * yet; after 2 minutes nobody settled it (a failed or lost settle), so the rules' outcome, this digest item, stands.
	 */
	@Query(nativeQuery = true, value = """
			select * from decision where guild_id = :guildId and user_id = :userId and outcome = 'DIGEST' and digested_at is null
			  and not ('AI_CLOSE_CALL_PENDING' = any(reason_codes) and created_at > now() - interval '2 minutes')
			order by created_at""")
	List<DecisionEntity> pendingDigest(@Param("guildId") long guildId, @Param("userId") long userId);

	@Query("select d.clusterId from DecisionEntity d where d.decisionId = :decisionId and d.clusterId is not null")
	Optional<UUID> clusterOf(@Param("decisionId") UUID decisionId);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = "update decision set digested_at = now() where decision_id in (:ids)")
	void markDigested(@Param("ids") Collection<UUID> ids);

	/** V-PRIV-03: the database cascades to deliveries and feedback. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DecisionEntity d where d.guildId = :guildId and d.userId = :userId")
	void deleteForMember(@Param("guildId") long guildId, @Param("userId") long userId);

	// ------------------------------------------------------------------ journal and outbox reads (scalars)

	/** An edit or delete of this message arrived after the given revision. */
	@Query(nativeQuery = true, value = "select exists (select 1 from source_event where message_id = :messageId and revision > :revision)")
	boolean newerRevisionExists(@Param("messageId") long messageId, @Param("revision") int revision);

	/** The understanding recorded for a revision (JSON text), if it was processed. */
	@Query(nativeQuery = true, value = "select cast(signals as text) from source_event where event_id = :eventId and signals is not null")
	Optional<String> signalsOf(@Param("eventId") UUID eventId);

	/** V-DEC-05: a real push (queued, sending or sent) to this member about this cluster within the cooldown. */
	@Query(nativeQuery = true, value = """
			select exists (select 1 from delivery_outbox o join decision d using (decision_id)
			               where o.guild_id = :guildId and o.user_id = :userId and d.cluster_id = :clusterId
			               and o.status in ('PENDING', 'SENDING', 'SENT') and o.created_at > now() - make_interval(mins => :minutes))""")
	boolean pushedAboutClusterWithin(@Param("guildId") long guildId, @Param("userId") long userId, @Param("clusterId") UUID clusterId,
			@Param("minutes") int minutes);

	/** V-DEC-06: real pushes (sent or queued) to this member in the last hour. */
	@Query(nativeQuery = true, value = """
			select count(*) from delivery_outbox where guild_id = :guildId and user_id = :userId
			and status in ('PENDING', 'SENDING', 'SENT') and created_at > now() - interval '1 hour'""")
	long pushesInLastHour(@Param("guildId") long guildId, @Param("userId") long userId);
}
