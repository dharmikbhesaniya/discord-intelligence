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
	/** A later message escalates the cluster when urgency rises by at least this much. */
	static final double ESCALATION_STEP = 0.2;
	/** Fingerprint windows: incidents and security alerts, and other kinds (by topic). */
	static final int SEVERE_WINDOW_MINUTES = 60, OTHER_WINDOW_MINUTES = 10;
	static final String OPEN = "OPEN", ESCALATED = "ESCALATED", RESOLVED = "RESOLVED";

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

	private final EventClusterRepository clusters;

	ClusterService(EventClusterRepository clusters) {
		this.clusters = clusters;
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
			existing = severe ? sameIncident(fingerprint(m, s, true), entities, SEVERE_WINDOW_MINUTES)
					: byFingerprint(fingerprint(m, s, false), OTHER_WINDOW_MINUTES);
		}
		if (existing.isEmpty()) {
			UUID id = clusters.insertCluster(m.guildId(), m.channelId(), m.threadId(), fingerprint(m, s, severe), s.eventType(),
					resolves ? RESOLVED : OPEN, s.urgency(), entities.toArray(String[]::new), resolves ? m.createdAt() : null);
			return new Assignment(id, false, false, null, s.eventType(), false, Set.of(m.authorId()), m.eventId());
		}
		Cluster c = existing.get();
		// A new non-resolution message after a resolution reopens the cluster, and that counts as an escalation
		// ("it's down again" must reach people even if they were told about the first outage minutes ago).
		// DEV-08: only fresh evidence reopens: the new message must itself report an incident or security problem.
		// DEV-09: and it must be new: not an edit, and posted after the message that resolved it (not a caught-up older report).
		boolean fresh = !edit && (c.resolvedAt() == null || m.createdAt().isAfter(c.resolvedAt()));
		boolean reopened = RESOLVED.equals(c.state()) && !resolves && severe && fresh;
		boolean stillResolved = RESOLVED.equals(c.state()) && !reopened && !resolves;
		boolean denies = denies(m.text());
		// Only answers count as confirmations: the first report plus replies and thread messages. Unrelated messages that
		// merely share a channel (same fingerprint) are not people confirming the same problem.
		Scope scope = scope(m);
		UUID root = root(c.id(), scope).orElse(null);
		boolean answer = "REPLY".equals(via) || "THREAD".equals(via);
		Set<Long> reporters = answer ? reporters(c.id(), root, m, scope, denies) : Set.of(m.authorId());
		boolean confirmed = answer && !resolves && !denies && EventSignals.SEVERE.contains(c.eventType()) && c.maxUrgency() < URGENT
				&& reporters.size() >= CONFIRMING_REPORTERS && reportersBefore(c.id(), root, m, scope) < CONFIRMING_REPORTERS;
		boolean escalation = !stillResolved && (s.urgency() >= c.maxUrgency() + ESCALATION_STEP || reopened || confirmed);
		String state = resolves || stillResolved ? RESOLVED : escalation ? ESCALATED : c.state();
		double newMax = confirmed ? 1.0 : s.urgency();
		clusters.recordMessage(c.id(), newMax, state, entities.toArray(String[]::new),
				denies && !java.util.Arrays.asList(c.deniers()).contains(m.authorId()), m.authorId(), resolves, m.createdAt());
		return new Assignment(c.id(), escalation, resolves, via, c.eventType(), confirmed, reporters, root);
	}

	/** The cluster of the message this one replies to, or of the thread's starting message (recent, same server). */
	private Optional<Cluster> conversationCluster(JournaledMessage m) {
		Optional<Cluster> reply = clusters.replyCluster(m.eventId(), CONTEXT_HOURS).map(ClusterService::cluster);
		if (reply.isPresent() || m.threadId() == null) {
			return reply;
		}
		return clusters.threadStarterCluster(m.threadId(), m.guildId(), m.messageId(), CONTEXT_HOURS).map(ClusterService::cluster);
	}

	/** An identical message (keyed content hash) posted in another place of the same server shortly before. */
	private Optional<Cluster> crossPostCluster(JournaledMessage m) {
		return clusters.crossPostCluster(m.eventId(), CROSSPOST_MINUTES).map(ClusterService::cluster);
	}

	private Optional<Cluster> byFingerprint(byte[] fp, int windowMinutes) {
		return clusters.lockLatestByFingerprint(fp, windowMinutes).map(ClusterService::cluster);
	}

	/**
	 * DEV-09: an open incident in the same channel/thread that is about the same thing: they share a specific name, or one
	 * of them names nothing (then the most recent one). Otherwise this is a separate incident.
	 */
	private Optional<Cluster> sameIncident(byte[] fp, Set<String> entities, int windowMinutes) {
		List<Cluster> recent = clusters.recentByFingerprint(fp, windowMinutes).stream().map(ClusterService::cluster).toList();
		return recent.stream()
				.filter(c -> entities.isEmpty() || c.entities().isEmpty() || c.entities().stream().anyMatch(entities::contains))
				.findFirst().flatMap(c -> lock(c.id()));
	}

	/** DEV-09: the incident an edited message's earlier version belonged to. */
	private Optional<UUID> previousRevisionCluster(JournaledMessage m) {
		return clusters.previousRevisionCluster(m.messageId(), m.revision());
	}

	private Optional<Cluster> lock(UUID id) {
		return clusters.lock(id).map(ClusterService::cluster);
	}

	private static Cluster cluster(EventClusterRepository.ClusterRow r) {
		return new Cluster(r.getClusterId(), r.getMaxUrgency().doubleValue(), r.getState(), r.getEventType(),
				r.getEntities() == null ? List.of() : List.of(r.getEntities()),
				r.getResolvedAt() == null ? null : r.getResolvedAt().atOffset(java.time.ZoneOffset.UTC),
				r.getDeniers() == null ? new Long[0] : r.getDeniers());
	}

	/** Distinct people in the conversation (first report, replies, thread messages) within the window, plus this author. */
	private Set<Long> reporters(UUID clusterId, UUID root, JournaledMessage m, Scope scope, boolean denies) {
		Set<Long> out = new HashSet<>(scope.threadOnly()
				? clusters.threadReporters(clusterId, CONFIRMATION_MINUTES, m.eventId(), root, scope.threadId())
				: clusters.channelReporters(clusterId, CONFIRMATION_MINUTES, m.eventId(), root, scope.channelId()));
		if (!denies) {
			out.add(m.authorId());                                         // DEV-09: a denial doesn't confirm
		}
		return out;
	}

	private int reportersBefore(UUID clusterId, UUID root, JournaledMessage m, Scope scope) {
		return (int) (scope.threadOnly()
				? clusters.countThreadReporters(clusterId, CONFIRMATION_MINUTES, m.eventId(), root, scope.threadId())
				: clusters.countChannelReporters(clusterId, CONFIRMATION_MINUTES, m.eventId(), root, scope.channelId()));
	}

	/**
	 * DEV-03: where a message's conversation context may come from — only places that everyone who can see the message
	 * can also see: a channel together with the public threads started from its messages (they share its visibility), or
	 * any other thread (private, or not started from a message) on its own. A cross-posted copy in another channel still
	 * joins the cluster (one DM per event) but never lends its words, topics or reporters to this conversation.
	 *
	 * @param threadId non-null: that thread on its own; null: the channel and the threads started from its messages
	 */
	record Scope(Long threadId, long channelId) {

		boolean threadOnly() {
			return threadId != null;
		}
	}

	private Scope scope(JournaledMessage m) {
		boolean starterThread = m.threadId() != null && clusters.isStarterThread(m.threadId(), m.channelId());
		if (m.threadId() != null && !starterThread) {
			return new Scope(m.threadId(), m.channelId());
		}
		return new Scope(null, m.channelId());
	}

	/** The cluster's first message within this conversation's scope (DEV-03: never one from another channel). */
	private Optional<UUID> root(UUID clusterId, Scope scope) {
		return scope.threadOnly() ? clusters.threadRoot(clusterId, scope.threadId()) : clusters.channelRoot(clusterId, scope.channelId());
	}

	private boolean isReply(JournaledMessage m) {
		return clusters.isReply(m.eventId()).orElse(false);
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
