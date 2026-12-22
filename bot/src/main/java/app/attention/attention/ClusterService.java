package app.attention.attention;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import app.attention.events.JournaledMessage;
import app.attention.text.Tokens;
import app.attention.understanding.EventSignals;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Groups messages about the same thing into one event cluster (blueprint §6.4), so a 20-message incident notifies
 * once. In order:
 * <ol>
 * <li><b>Conversation context</b>: a reply, or a message in a thread, joins the cluster of the message it answers / the
 * thread's starting message (within {@link #CONTEXT_HOURS}) — unless it is itself a new incident of another kind.
 * "Fixed, rolled back" in an incident's thread therefore resolves that incident.</li>
 * <li><b>Cross-posts</b>: the same text (≥ {@link #CROSSPOST_MIN_TOKENS} words, matched by the keyed content hash)
 * posted elsewhere in the server within {@link #CROSSPOST_MINUTES} joins the first copy's cluster.</li>
 * <li><b>Fingerprint</b>: incidents and security alerts per channel/thread for 60 minutes; other kinds also by topic for
 * 10 minutes.</li>
 * </ol>
 * A later message escalates the cluster when urgency rises by ≥ 0.2, or when it reopens a resolved one. <b>Crowd
 * confirmation</b>: when {@link #CONFIRMING_REPORTERS} different people have posted in an incident cluster within
 * {@link #CONFIRMATION_MINUTES} and it wasn't urgent yet, the cluster is confirmed (escalation).
 */
@Component
class ClusterService {

	static final List<String> RESOLVED_TERMS = List.of("resolved", "recovered", "back to normal", "back up", "fixed", "all clear", "rolled back",
			"no longer down", "all good");
	/** DEV-08: wording before a resolution term that makes it not (yet) true: negation, hedging, plans, conditions. */
	private static final java.util.Set<String> NEGATIONS = java.util.Set.of("not", "no", "never", "isn't", "isnt", "hasn't", "hasnt", "wasn't",
			"wasnt", "aren't", "arent", "haven't", "havent", "didn't", "didnt", "doesn't", "doesnt", "won't", "wont", "nothing", "nor");
	private static final java.util.Set<String> HEDGES = java.util.Set.of("will", "should", "would", "might", "may", "could", "hopefully", "hope",
			"expect", "expected", "eta", "once", "if", "when", "until", "unless", "thought", "think", "maybe", "probably", "trying", "try",
			"soon", "tomorrow", "later", "pending", "waiting", "need", "needs");
	private static final java.util.Set<String> QUESTION_STARTS = java.util.Set.of("is", "are", "has", "have", "did", "was", "were", "does", "do",
			"any", "anyone", "can", "could", "will");
	/** DEV-08: evidence that the problem is still there; it outweighs any resolution word in the same message. */
	private static final java.util.regex.Pattern STILL_BROKEN = java.util.regex.Pattern.compile(
			"\\b(still (down|failing|broken|erroring|seeing|getting|not|happening|an issue)|(down|failing|broken|erroring) again"
					+ "|not working|didn'?t work|did not work|(rollback|roll back|fix|restart|redeploy|deploy|patch|failover) failed"
					+ "|failed to (fix|recover|roll back|rollback|restart))\\b");
	static final int CONTEXT_HOURS = 6;
	static final int CROSSPOST_MINUTES = 60;
	static final int CROSSPOST_MIN_TOKENS = 6;
	static final int CONFIRMING_REPORTERS = 3;
	static final int CONFIRMATION_MINUTES = 30;
	static final double URGENT = 0.8;

	/**
	 * @param linkedVia   REPLY, THREAD, CROSSPOST, or null (joined or created by fingerprint)
	 * @param clusterType the cluster's kind of message (its first message's type)
	 * @param confirmed   this message made the incident crowd-confirmed (see class doc)
	 * @param reporters   distinct people who posted in the cluster within the confirmation window, including this one
	 * @param rootEventId the cluster's first message
	 */
	record Assignment(UUID clusterId, boolean escalation, boolean resolved, String linkedVia, String clusterType, boolean confirmed,
			Set<Long> reporters, UUID rootEventId) {

		Assignment(UUID clusterId, boolean escalation, boolean resolved) {
			this(clusterId, escalation, resolved, null, null, false, Set.of(), null);
		}

		Assignment withEscalation(boolean e) {
			return new Assignment(clusterId, e, resolved, linkedVia, clusterType, confirmed, reporters, rootEventId);
		}
	}

	private record Cluster(UUID id, double maxUrgency, String state, String eventType, List<String> entities,
			java.time.OffsetDateTime resolvedAt, Long[] deniers) {
	}

	/** DEV-09: words that say something is wrong, or are too general to tell two incidents apart. */
	private static final Set<String> GENERIC = Set.of("the", "and", "for", "with", "from", "this", "that", "are", "was", "were", "has", "have",
			"had", "been", "being", "our", "ours", "you", "your", "all", "any", "some", "too", "also", "now", "just", "right", "today", "again",
			"still", "very", "really", "everyone", "everybody", "anyone", "someone", "everything", "everywhere", "nothing", "users", "user",
			"customers", "customer", "people", "team", "folks", "alert", "alerts", "warning", "critical", "urgent", "sev", "incident", "outage",
			"outages", "down", "downtime", "failing", "failed", "fails", "fail", "failure", "failures", "error", "errors", "erroring", "broken",
			"broke", "timeout", "timeouts", "timing", "slow", "degraded", "unavailable", "unreachable", "returning", "throwing", "getting", "seeing",
			"responding", "working", "loading", "crashing", "crash", "crashed", "issue", "issues", "problem", "problems", "production", "prod",
			"live", "service", "services", "server", "servers", "api", "apis", "app", "site", "website", "system", "systems", "platform",
			"request", "requests", "status", "http", "https", "not", "can", "cant", "can't", "won", "isn", "aren", "didn", "doesn");
	private static final java.util.regex.Pattern DENIAL = java.util.regex.Pattern.compile(
			"\\b(works? (fine )?for (me|us)|working (fine )?for (me|us)|(fine|ok|okay|all good|works) (here|for me|for us|on my end|on our end)"
					+ "|no (issues?|problems?)( here| for (me|us)| on (my|our) end)?|not (seeing|having|getting) (it|this|that|any|the|issues?|errors?)"
					+ "|can'?t reproduce|cannot reproduce|unable to reproduce|looks fine|seems fine|it'?s fine)\\b");

	/** DEV-09: the specific names in a message (services, components, regions), lower-case, without generic incident words. */
	static Set<String> entities(String text) {
		Set<String> out = new java.util.TreeSet<>();
		if (text == null) {
			return out;
		}
		for (String w : text.toLowerCase(java.util.Locale.ROOT).replace('’', '\'').split("[^a-z0-9]+")) {
			if (w.length() >= 3 && !w.matches("\\d+s?") && !GENERIC.contains(w)) {
				out.add(w);
			}
		}
		return out;
	}

	/** DEV-09: "works for me", "fine here", "can't reproduce": the author says the problem isn't happening for them. */
	static boolean denies(String text) {
		return text != null && DENIAL.matcher(text.toLowerCase(java.util.Locale.ROOT).replace('’', '\'')).find();
	}

	private final JdbcClient jdbc;

	ClusterService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Assignment assign(JournaledMessage m, EventSignals s) {
		boolean severe = EventSignals.SEVERE.contains(s.eventType());
		boolean resolves = resolves(m.text());
		boolean edit = "EDIT".equals(m.op());
		Set<String> entities = entities(m.text());
		String via = null;
		Optional<Cluster> existing = Optional.empty();
		// DEV-09: an edit stays with the incident its earlier version belonged to.
		if (edit) {
			existing = previousRevisionCluster(m).flatMap(this::lock);
			if (existing.isPresent()) {
				via = "EDIT";
			}
		}
		Optional<Cluster> context = existing.isPresent() ? Optional.empty() : conversationCluster(m);
		if (context.isPresent()) {
			String parentType = context.get().eventType();
			// A reply that is itself a new incident of another kind starts its own cluster.
			if (!severe || s.eventType().equals(parentType)) {
				existing = lock(context.get().id());
				via = m.threadId() != null && !isReply(m) ? "THREAD" : "REPLY";
			}
		}
		if (existing.isEmpty() && Tokens.of(m.text()).size() >= CROSSPOST_MIN_TOKENS) {
			existing = crossPostCluster(m).flatMap(c -> lock(c.id()));
			if (existing.isPresent()) {
				via = "CROSSPOST";
			}
		}
		if (existing.isEmpty()) {
			existing = severe ? sameIncident(fingerprint(m, s, true), entities, 60) : byFingerprint(fingerprint(m, s, false), 10);
		}
		if (existing.isEmpty()) {
			UUID id = jdbc.sql("""
					insert into event_cluster (guild_id, channel_id, thread_id, fingerprint, event_type, state, max_urgency, entities, resolved_at)
					values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning cluster_id""")
					.params(m.guildId(), m.channelId(), m.threadId(), fingerprint(m, s, severe), s.eventType(), resolves ? "RESOLVED" : "OPEN",
							s.urgency(), entities.toArray(String[]::new), resolves ? m.createdAt() : null)
					.query(UUID.class).single();
			return new Assignment(id, false, false, null, s.eventType(), false, Set.of(m.authorId()), m.eventId());
		}
		Cluster c = existing.get();
		// A new non-resolution message after a resolution reopens the cluster, and that counts as an escalation
		// ("it's down again" must reach people even if they were told about the first outage minutes ago).
		// DEV-08: only fresh evidence reopens: the new message must itself report an incident or security problem.
		// DEV-09: and it must be new: not an edit, and posted after the message that resolved it (not a caught-up older report).
		boolean fresh = !edit && (c.resolvedAt() == null || m.createdAt().isAfter(c.resolvedAt()));
		boolean reopened = "RESOLVED".equals(c.state()) && !resolves && severe && fresh;
		boolean stillResolved = "RESOLVED".equals(c.state()) && !reopened && !resolves;
		boolean denies = denies(m.text());
		// Only answers count as confirmations: the first report plus replies and thread messages. Unrelated messages that
		// merely share a channel (same fingerprint) are not people confirming the same problem.
		Scope scope = scope(m);
		UUID root = root(c.id(), scope).orElse(null);
		boolean answer = "REPLY".equals(via) || "THREAD".equals(via);
		Set<Long> reporters = answer ? reporters(c.id(), root, m, scope, denies) : Set.of(m.authorId());
		boolean confirmed = answer && !resolves && !denies && EventSignals.SEVERE.contains(c.eventType()) && c.maxUrgency() < URGENT
				&& reporters.size() >= CONFIRMING_REPORTERS && reportersBefore(c.id(), root, m, scope) < CONFIRMING_REPORTERS;
		boolean escalation = !stillResolved && (s.urgency() >= c.maxUrgency() + 0.2 || reopened || confirmed);
		String state = resolves || stillResolved ? "RESOLVED" : escalation ? "ESCALATED" : c.state();
		double newMax = confirmed ? 1.0 : s.urgency();
		jdbc.sql("""
				update event_cluster set last_seen = now(), max_urgency = greatest(max_urgency, ?), state = ?,
				    entities = (select coalesce(array_agg(e), '{}') from (select distinct unnest(entities || ?::text[]) as e limit 40) x),
				    deniers = case when ? then array_append(deniers, ?) else deniers end,
				    resolved_at = case when ? then ? else resolved_at end
				where cluster_id = ?""")
				.params(newMax, state, entities.toArray(String[]::new), denies && !java.util.Arrays.asList(c.deniers()).contains(m.authorId()),
						m.authorId(), resolves, m.createdAt(), c.id()).update();
		return new Assignment(c.id(), escalation, resolves, via, c.eventType(), confirmed, reporters, root);
	}

	/** The cluster of the message this one replies to, or of the thread's starting message (recent, same server). */
	private Optional<Cluster> conversationCluster(JournaledMessage m) {
		Optional<Cluster> reply = jdbc.sql("""
				select c.cluster_id, c.max_urgency, c.state, c.event_type, c.entities, c.resolved_at, c.deniers
				from source_event cur
				join source_event par on par.message_id = cur.reply_to_message_id and par.guild_id = cur.guild_id
				join event_cluster c on c.cluster_id = par.cluster_id
				where cur.event_id = ? and c.last_seen >= now() - make_interval(hours => ?)
				order by par.revision desc limit 1""")
				.params(m.eventId(), CONTEXT_HOURS).query(this::cluster).optional();
		if (reply.isPresent() || m.threadId() == null) {
			return reply;
		}
		return jdbc.sql("""
				select c.cluster_id, c.max_urgency, c.state, c.event_type, c.entities, c.resolved_at, c.deniers
				from source_event par join event_cluster c on c.cluster_id = par.cluster_id
				where par.message_id = ? and par.guild_id = ? and par.message_id <> ?
				  and c.last_seen >= now() - make_interval(hours => ?)
				order by par.revision desc limit 1""")
				.params(m.threadId(), m.guildId(), m.messageId(), CONTEXT_HOURS).query(this::cluster).optional();
	}

	/** An identical message (keyed content hash) posted in another place of the same server shortly before. */
	private Optional<Cluster> crossPostCluster(JournaledMessage m) {
		return jdbc.sql("""
				select c.cluster_id, c.max_urgency, c.state, c.event_type, c.entities, c.resolved_at, c.deniers
				from source_event cur
				join source_event par on par.content_hash = cur.content_hash and par.guild_id = cur.guild_id
				     and par.message_id <> cur.message_id
				     and (par.channel_id <> cur.channel_id or par.thread_id is distinct from cur.thread_id)
				join event_cluster c on c.cluster_id = par.cluster_id
				where cur.event_id = ? and cur.content_hash is not null
				  and par.received_at >= now() - make_interval(mins => ?)
				order by par.received_at limit 1""")
				.params(m.eventId(), CROSSPOST_MINUTES).query(this::cluster).optional();
	}

	private Optional<Cluster> byFingerprint(byte[] fp, int windowMinutes) {
		return jdbc.sql("""
				select %s from event_cluster
				where fingerprint = ? and last_seen >= now() - make_interval(mins => ?)
				order by last_seen desc limit 1 for update""".formatted(CLUSTER_COLUMNS))
				.params(fp, windowMinutes).query(this::cluster).optional();
	}

	/**
	 * DEV-09: an open incident in the same channel/thread that is about the same thing: they share a specific name, or one
	 * of them names nothing (then the most recent one). Otherwise this is a separate incident.
	 */
	private Optional<Cluster> sameIncident(byte[] fp, Set<String> entities, int windowMinutes) {
		List<Cluster> recent = jdbc.sql("""
				select %s from event_cluster
				where fingerprint = ? and last_seen >= now() - make_interval(mins => ?)
				order by last_seen desc limit 20""".formatted(CLUSTER_COLUMNS))
				.params(fp, windowMinutes).query(this::cluster).list();
		return recent.stream()
				.filter(c -> entities.isEmpty() || c.entities().isEmpty() || c.entities().stream().anyMatch(entities::contains))
				.findFirst().flatMap(c -> lock(c.id()));
	}

	/** DEV-09: the incident an edited message's earlier version belonged to. */
	private Optional<UUID> previousRevisionCluster(JournaledMessage m) {
		return jdbc.sql("""
				select cluster_id from source_event where message_id = ? and revision < ? and cluster_id is not null
				order by revision desc limit 1""").params(m.messageId(), m.revision()).query(UUID.class).optional();
	}

	private static final String CLUSTER_COLUMNS = "cluster_id, max_urgency, state, event_type, entities, resolved_at, deniers";

	private Optional<Cluster> lock(UUID id) {
		return jdbc.sql("select " + CLUSTER_COLUMNS + " from event_cluster where cluster_id = ? for update")
				.param(id).query(this::cluster).optional();
	}

	private Cluster cluster(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
		java.sql.Array e = rs.getArray(5);
		java.sql.Array d = rs.getArray(7);
		return new Cluster(rs.getObject(1, UUID.class), rs.getDouble(2), rs.getString(3), rs.getString(4),
				e == null ? List.of() : List.of((String[]) e.getArray()), rs.getObject(6, java.time.OffsetDateTime.class),
				d == null ? new Long[0] : (Long[]) d.getArray());
	}

	/** Distinct people in the conversation (first report, replies, thread messages) within the window, plus this author. */
	private Set<Long> reporters(UUID clusterId, UUID root, JournaledMessage m, Scope scope, boolean denies) {
		Set<Long> out = new HashSet<>(jdbc.sql(CONVERSATION_AUTHORS.formatted("distinct author_id") + " and " + scope.sql())
				.params(params(scope, clusterId, CONFIRMATION_MINUTES, m.eventId(), root)).query(Long.class).list());
		if (!denies) {
			out.add(m.authorId());                                         // DEV-09: a denial doesn't confirm
		}
		return out;
	}

	private int reportersBefore(UUID clusterId, UUID root, JournaledMessage m, Scope scope) {
		return jdbc.sql(CONVERSATION_AUTHORS.formatted("count(distinct author_id)") + " and " + scope.sql())
				.params(params(scope, clusterId, CONFIRMATION_MINUTES, m.eventId(), root)).query(Integer.class).single();
	}

	/**
	 * DEV-03: where a message's conversation context may come from — only places that everyone who can see the message
	 * can also see: a channel together with the public threads started from its messages (they share its visibility), or
	 * any other thread (private, or not started from a message) on its own. A cross-posted copy in another channel still
	 * joins the cluster (one DM per event) but never lends its words, topics or reporters to this conversation.
	 */
	record Scope(String sql, List<Object> args) {
	}

	private Scope scope(JournaledMessage m) {
		boolean starterThread = m.threadId() != null && jdbc.sql(
				"select exists (select 1 from source_event where message_id = ? and channel_id = ? and thread_id is null)")
				.params(m.threadId(), m.channelId()).query(Boolean.class).single();
		if (m.threadId() != null && !starterThread) {
			return new Scope("thread_id = ?", List.of(m.threadId()));
		}
		return new Scope("channel_id = ? and (thread_id is null or thread_id in "
				+ "(select message_id from source_event where channel_id = ? and thread_id is null))", List.of(m.channelId(), m.channelId()));
	}

	private static Object[] params(Scope scope, Object... first) {
		List<Object> all = new java.util.ArrayList<>(java.util.Arrays.asList(first));
		all.addAll(scope.args());
		return all.toArray();
	}

	private static final String CONVERSATION_AUTHORS = """
			select %s from source_event
			where cluster_id = ? and received_at >= now() - make_interval(mins => ?) and event_id <> ?
			  and (event_id = ? or reply_to_message_id is not null or thread_id is not null)
			  and not exists (select 1 from event_cluster d where d.cluster_id = source_event.cluster_id and source_event.author_id = any(d.deniers))""";

	/** The cluster's first message within this conversation's scope (DEV-03: never one from another channel). */
	private Optional<UUID> root(UUID clusterId, Scope scope) {
		return jdbc.sql("select event_id from source_event where cluster_id = ? and " + scope.sql() + " order by received_at, revision limit 1")
				.params(params(scope, clusterId)).query(UUID.class).optional();
	}

	private boolean isReply(JournaledMessage m) {
		return jdbc.sql("select reply_to_message_id is not null from source_event where event_id = ?").param(m.eventId())
				.query(Boolean.class).optional().orElse(false);
	}

	/**
	 * DEV-08: whether a message says, plainly and now, that the problem is over. Quoted lines ("> …") don't count; any sign
	 * that it is still broken wins; otherwise one of its own sentences must state a resolution term with no negation just
	 * before it, no hedge, plan or condition before it in that sentence, and not as a question.
	 */
	static boolean resolves(String text) {
		if (text == null) {
			return false;
		}
		String own = java.util.Arrays.stream(text.split("\\R")).filter(l -> !l.stripLeading().startsWith(">"))
				.collect(java.util.stream.Collectors.joining("\n")).toLowerCase(java.util.Locale.ROOT).replace('’', '\'');
		if (STILL_BROKEN.matcher(own).find()) {
			return false;
		}
		for (String sentence : own.split("(?<=[.!?;\\n])|\\bbut\\b|\\bhowever\\b")) {
			if (sentenceResolves(sentence)) {
				return true;
			}
		}
		return false;
	}

	private static boolean sentenceResolves(String sentence) {
		String trimmed = sentence.strip();
		List<String> words = java.util.Arrays.stream(trimmed.split("[^a-z0-9']+")).filter(w -> !w.isEmpty()).toList();
		if (words.isEmpty() || trimmed.endsWith("?") || QUESTION_STARTS.contains(words.get(0))) {
			return false;
		}
		for (String term : RESOLVED_TERMS) {
			List<String> t = List.of(term.split(" "));
			for (int i = 0; i + t.size() <= words.size(); i++) {
				if (!words.subList(i, i + t.size()).equals(t)) {
					continue;
				}
				List<String> before = words.subList(0, i);
				List<String> near = before.subList(Math.max(0, before.size() - 3), before.size());
				if (near.stream().noneMatch(NEGATIONS::contains) && before.stream().noneMatch(HEDGES::contains)) {
					return true;
				}
			}
		}
		return false;
	}

	private static byte[] fingerprint(JournaledMessage m, EventSignals s, boolean severe) {
		String key = m.guildId() + "|" + m.channelId() + "|" + m.threadId() + "|" + s.eventType() + (severe ? "" : "|" + String.join(",", s.topics()));
		try {
			return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
