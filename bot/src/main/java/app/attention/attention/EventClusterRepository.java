package app.attention.attention;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table {@code event_cluster}, plus the clustering stage's reads of the journal (scalars and projections; the journal
 * belongs to the events module). Every query is a constant; values are bound parameters. All of it stays native: row
 * locks ({@code for update}), {@code returning}, text[]/bigint[] array operations and interval arithmetic.
 *
 * <p>Conversation queries come in two fixed variants, one per scope (DEV-03): a thread on its own ({@code thread_id =
 * :threadId}), or a channel together with the threads started from its messages.
 */
interface EventClusterRepository extends JpaRepository<EventClusterEntity, UUID> {

	/** A cluster row as the clustering stage reads it (never a managed entity, so a re-read under lock is always fresh). */
	interface ClusterRow {

		UUID getClusterId();

		BigDecimal getMaxUrgency();

		String getState();

		String getEventType();

		String[] getEntities();

		Instant getResolvedAt();

		Long[] getDeniers();
	}

	@Transactional
	@Query(nativeQuery = true, value = """
			insert into event_cluster (guild_id, channel_id, thread_id, fingerprint, event_type, state, max_urgency, entities, resolved_at)
			values (:guildId, :channelId, :threadId, :fingerprint, :eventType, :state, :maxUrgency, cast(:entities as text[]), :resolvedAt)
			returning cluster_id""")
	UUID insertCluster(@Param("guildId") long guildId, @Param("channelId") long channelId, @Param("threadId") Long threadId,
			@Param("fingerprint") byte[] fingerprint, @Param("eventType") String eventType, @Param("state") String state,
			@Param("maxUrgency") double maxUrgency, @Param("entities") String[] entities, @Param("resolvedAt") OffsetDateTime resolvedAt);

	/** A new message in a (locked) cluster: urgency, state, names (at most 40), deniers and resolution time. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update event_cluster set last_seen = now(), max_urgency = greatest(max_urgency, :newMax), state = :state,
			    entities = (select coalesce(array_agg(e), '{}') from (select distinct unnest(entities || cast(:entities as text[])) as e limit 40) x),
			    deniers = case when :addDenier then array_append(deniers, :authorId) else deniers end,
			    resolved_at = case when :resolves then :resolvedAt else resolved_at end
			where cluster_id = :clusterId""")
	void recordMessage(@Param("clusterId") UUID clusterId, @Param("newMax") double newMax, @Param("state") String state,
			@Param("entities") String[] entities, @Param("addDenier") boolean addDenier, @Param("authorId") long authorId,
			@Param("resolves") boolean resolves, @Param("resolvedAt") OffsetDateTime resolvedAt);

	@Query(nativeQuery = true, value = """
			select cluster_id as "clusterId", max_urgency as "maxUrgency", state as "state", event_type as "eventType",
			       entities as "entities", resolved_at as "resolvedAt", deniers as "deniers"
			from event_cluster where cluster_id = :clusterId for update""")
	Optional<ClusterRow> lock(@Param("clusterId") UUID clusterId);

	/** The most recent cluster with this fingerprint seen within the window, locked. */
	@Query(nativeQuery = true, value = """
			select cluster_id as "clusterId", max_urgency as "maxUrgency", state as "state", event_type as "eventType",
			       entities as "entities", resolved_at as "resolvedAt", deniers as "deniers"
			from event_cluster
			where fingerprint = :fingerprint and last_seen >= now() - make_interval(mins => :minutes)
			order by last_seen desc limit 1 for update""")
	Optional<ClusterRow> lockLatestByFingerprint(@Param("fingerprint") byte[] fingerprint, @Param("minutes") int minutes);

	/** Up to 20 clusters with this fingerprint seen within the window, most recent first (not locked). */
	@Query(nativeQuery = true, value = """
			select cluster_id as "clusterId", max_urgency as "maxUrgency", state as "state", event_type as "eventType",
			       entities as "entities", resolved_at as "resolvedAt", deniers as "deniers"
			from event_cluster
			where fingerprint = :fingerprint and last_seen >= now() - make_interval(mins => :minutes)
			order by last_seen desc limit 20""")
	List<ClusterRow> recentByFingerprint(@Param("fingerprint") byte[] fingerprint, @Param("minutes") int minutes);

	/** The recent cluster of the message this revision replies to (same server). */
	@Query(nativeQuery = true, value = """
			select c.cluster_id as "clusterId", c.max_urgency as "maxUrgency", c.state as "state", c.event_type as "eventType",
			       c.entities as "entities", c.resolved_at as "resolvedAt", c.deniers as "deniers"
			from source_event cur
			join source_event par on par.message_id = cur.reply_to_message_id and par.guild_id = cur.guild_id
			join event_cluster c on c.cluster_id = par.cluster_id
			where cur.event_id = :eventId and c.last_seen >= now() - make_interval(hours => :hours)
			order by par.revision desc limit 1""")
	Optional<ClusterRow> replyCluster(@Param("eventId") UUID eventId, @Param("hours") int hours);

	/** The recent cluster of a thread's starting message (same server, not the message itself). */
	@Query(nativeQuery = true, value = """
			select c.cluster_id as "clusterId", c.max_urgency as "maxUrgency", c.state as "state", c.event_type as "eventType",
			       c.entities as "entities", c.resolved_at as "resolvedAt", c.deniers as "deniers"
			from source_event par join event_cluster c on c.cluster_id = par.cluster_id
			where par.message_id = :threadId and par.guild_id = :guildId and par.message_id <> :messageId
			  and c.last_seen >= now() - make_interval(hours => :hours)
			order by par.revision desc limit 1""")
	Optional<ClusterRow> threadStarterCluster(@Param("threadId") long threadId, @Param("guildId") long guildId,
			@Param("messageId") long messageId, @Param("hours") int hours);

	/** The first identical message (keyed content hash) posted in another place of the same server within the window. */
	@Query(nativeQuery = true, value = """
			select c.cluster_id as "clusterId", c.max_urgency as "maxUrgency", c.state as "state", c.event_type as "eventType",
			       c.entities as "entities", c.resolved_at as "resolvedAt", c.deniers as "deniers"
			from source_event cur
			join source_event par on par.content_hash = cur.content_hash and par.guild_id = cur.guild_id
			     and par.message_id <> cur.message_id
			     and (par.channel_id <> cur.channel_id or par.thread_id is distinct from cur.thread_id)
			join event_cluster c on c.cluster_id = par.cluster_id
			where cur.event_id = :eventId and cur.content_hash is not null
			  and par.received_at >= now() - make_interval(mins => :minutes)
			order by par.received_at limit 1""")
	Optional<ClusterRow> crossPostCluster(@Param("eventId") UUID eventId, @Param("minutes") int minutes);

	/** DEV-09: the cluster an earlier revision of a message belonged to. */
	@Query(nativeQuery = true, value = """
			select cluster_id from source_event where message_id = :messageId and revision < :revision and cluster_id is not null
			order by revision desc limit 1""")
	Optional<UUID> previousRevisionCluster(@Param("messageId") long messageId, @Param("revision") int revision);

	/** The thread was started from a message posted directly in this channel. */
	@Query(nativeQuery = true, value = """
			select exists (select 1 from source_event where message_id = :threadId and channel_id = :channelId and thread_id is null)""")
	boolean isStarterThread(@Param("threadId") long threadId, @Param("channelId") long channelId);

	@Query(nativeQuery = true, value = "select reply_to_message_id is not null from source_event where event_id = :eventId")
	Optional<Boolean> isReply(@Param("eventId") UUID eventId);

	// ------------------------------------------------------------------ conversation (DEV-03 scopes)

	/** Distinct people in a thread's conversation (first report, replies, thread messages) within the window, deniers excluded. */
	@Query(nativeQuery = true, value = """
			select distinct author_id from source_event
			where cluster_id = :clusterId and received_at >= now() - make_interval(mins => :minutes) and event_id <> :eventId
			  and (event_id = cast(:rootId as uuid) or reply_to_message_id is not null or thread_id is not null)
			  and not exists (select 1 from event_cluster d where d.cluster_id = source_event.cluster_id and source_event.author_id = any(d.deniers))
			  and thread_id = :threadId""")
	List<Long> threadReporters(@Param("clusterId") UUID clusterId, @Param("minutes") int minutes, @Param("eventId") UUID eventId,
			@Param("rootId") UUID rootId, @Param("threadId") long threadId);

	/** Like {@link #threadReporters}, for a channel and the threads started from its messages. */
	@Query(nativeQuery = true, value = """
			select distinct author_id from source_event
			where cluster_id = :clusterId and received_at >= now() - make_interval(mins => :minutes) and event_id <> :eventId
			  and (event_id = cast(:rootId as uuid) or reply_to_message_id is not null or thread_id is not null)
			  and not exists (select 1 from event_cluster d where d.cluster_id = source_event.cluster_id and source_event.author_id = any(d.deniers))
			  and channel_id = :channelId and (thread_id is null or thread_id in
			      (select message_id from source_event where channel_id = :channelId and thread_id is null))""")
	List<Long> channelReporters(@Param("clusterId") UUID clusterId, @Param("minutes") int minutes, @Param("eventId") UUID eventId,
			@Param("rootId") UUID rootId, @Param("channelId") long channelId);

	/** How many distinct people {@link #threadReporters} counts. */
	@Query(nativeQuery = true, value = """
			select count(distinct author_id) from source_event
			where cluster_id = :clusterId and received_at >= now() - make_interval(mins => :minutes) and event_id <> :eventId
			  and (event_id = cast(:rootId as uuid) or reply_to_message_id is not null or thread_id is not null)
			  and not exists (select 1 from event_cluster d where d.cluster_id = source_event.cluster_id and source_event.author_id = any(d.deniers))
			  and thread_id = :threadId""")
	long countThreadReporters(@Param("clusterId") UUID clusterId, @Param("minutes") int minutes, @Param("eventId") UUID eventId,
			@Param("rootId") UUID rootId, @Param("threadId") long threadId);

	/** How many distinct people {@link #channelReporters} counts. */
	@Query(nativeQuery = true, value = """
			select count(distinct author_id) from source_event
			where cluster_id = :clusterId and received_at >= now() - make_interval(mins => :minutes) and event_id <> :eventId
			  and (event_id = cast(:rootId as uuid) or reply_to_message_id is not null or thread_id is not null)
			  and not exists (select 1 from event_cluster d where d.cluster_id = source_event.cluster_id and source_event.author_id = any(d.deniers))
			  and channel_id = :channelId and (thread_id is null or thread_id in
			      (select message_id from source_event where channel_id = :channelId and thread_id is null))""")
	long countChannelReporters(@Param("clusterId") UUID clusterId, @Param("minutes") int minutes, @Param("eventId") UUID eventId,
			@Param("rootId") UUID rootId, @Param("channelId") long channelId);

	/** The cluster's first message within a thread. */
	@Query(nativeQuery = true, value = """
			select event_id from source_event where cluster_id = :clusterId and thread_id = :threadId
			order by received_at, revision limit 1""")
	Optional<UUID> threadRoot(@Param("clusterId") UUID clusterId, @Param("threadId") long threadId);

	/** The cluster's first message within a channel and the threads started from its messages. */
	@Query(nativeQuery = true, value = """
			select event_id from source_event where cluster_id = :clusterId and channel_id = :channelId and (thread_id is null or thread_id in
			    (select message_id from source_event where channel_id = :channelId and thread_id is null))
			order by received_at, revision limit 1""")
	Optional<UUID> channelRoot(@Param("clusterId") UUID clusterId, @Param("channelId") long channelId);
}
