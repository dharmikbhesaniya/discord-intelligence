package app.attention.attention;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import app.attention.candidates.Candidate;
import app.attention.candidates.CandidateEngine;
import app.attention.candidates.CandidateInput;
import app.attention.candidates.CandidateResult;
import app.attention.candidates.Reason;
import app.attention.delivery.DeliveryService;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.JournalReader;
import app.attention.events.JournaledMessage;
import app.attention.understanding.EventSignals;
import app.attention.understanding.Understanding;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * One message revision → understanding → cluster → candidates → a decision per candidate → outbox (F4).
 * Runs in one transaction; processing is idempotent (first worker to mark the revision processed wins).
 */
@Service
public class AttentionEngine {

	private final Understanding understanding;
	private final ClusterService clusters;
	private final CandidateEngine candidates;
	private final DecisionTable table;
	private final EnrollmentService enrollments;
	private final DeliveryService delivery;
	private final JournalReader journal;
	private final JdbcClient jdbc;
	private final TransactionTemplate tx;
	private final MeterRegistry meters;
	private final app.attention.guild.GuildService guilds;
	private final app.attention.authorization.MemberAccess access;
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AttentionEngine.class);
	private final JsonMapper json = JsonMapper.builder().build();
	/** DEV-16: settles close calls off the message lanes; null = in the caller's thread (tests). */
	private final java.util.concurrent.ThreadPoolExecutor closeCallWorkers;

	AttentionEngine(Understanding understanding, ClusterService clusters, CandidateEngine candidates, DecisionTable table,
			EnrollmentService enrollments, DeliveryService delivery, JournalReader journal, JdbcClient jdbc, TransactionTemplate tx,
			MeterRegistry meters, app.attention.guild.GuildService guilds, app.attention.authorization.MemberAccess access,
			PipelineProperties pipeline) {
		this.closeCallWorkers = pipeline.closeCallThreads() <= 0 ? null : new java.util.concurrent.ThreadPoolExecutor(
				pipeline.closeCallThreads(), pipeline.closeCallThreads(), 60, java.util.concurrent.TimeUnit.SECONDS,
				new java.util.concurrent.ArrayBlockingQueue<>(Math.max(1, pipeline.closeCallQueue())),
				Thread.ofPlatform().name("close-call-", 0).daemon(true).factory());
		this.guilds = guilds;
		this.access = access;
		this.understanding = understanding;
		this.clusters = clusters;
		this.candidates = candidates;
		this.table = table;
		this.enrollments = enrollments;
		this.delivery = delivery;
		this.journal = journal;
		this.jdbc = jdbc;
		this.tx = tx;
		this.meters = meters;
	}

	/** Cheap rule-only signals, used to pick a lane. Never calls a model. */
	EventSignals laneSignals(JournaledMessage m) {
		return understanding.rulesOnly(m.text() == null ? "" : m.text(), !m.mentionedUsers().isEmpty());
	}

	/** @return number of decisions written (0 if already processed, not a new message, or no candidates) */
	public int process(JournaledMessage m) {
		Instant started = Instant.now();
		if (!"DELETE".equals(m.op()) && m.text() == null) {
			// DEV-21: no text to judge (journaled while nobody had opted in, or its text expired before it was processed; live
			// messages always carry their text). Nothing is decided as if it said something; marked done so it isn't swept again.
			journal.markProcessed(m.eventId(), null, null);
			meters.counter("attention.pipeline.no_text").increment();
			return 0;
		}
		// Understanding may call Jev (≤ timeout), so it runs before the transaction, never inside it. One call at most: the
		// second opinion when the rules are unsure, and "is it about X?" for what members follow (P69).
		Understanding.Understood understood = "DELETE".equals(m.op()) ? null
				: understanding.understand(m.guildId(), m.text() == null ? "" : m.text(), !m.mentionedUsers().isEmpty(), interests(m), m.backfill());
		EventSignals signals = understood == null ? null : understood.signals();
		java.util.Set<String> meaning = understood == null ? java.util.Set.of() : understood.meaning();
		// P69: members whose score lands right at the DM line are held in the digest until Jev judges them, after commit.
		List<Pending> pending = understood != null && !m.backfill() && understanding.closeCallsAvailable(m.guildId()) ? new ArrayList<>() : null;
		Integer n = tx.execute(status -> {
			if ("DELETE".equals(m.op())) {
				journal.markProcessed(m.eventId(), null, null);              // pending DMs are cancelled by MessageDeleted
				return 0;
			}
			boolean edit = "EDIT".equals(m.op());
			ClusterService.Assignment assigned = clusters.assign(m, signals);
			// Crowd confirmation: several people confirmed a suspected incident ("same here", "me too"). Judge this message as
			// that incident at full urgency, and match members against the first report's words too.
			EventSignals s = assigned.confirmed() ? confirmedSignals(assigned, signals) : signals;
			String matchText = assigned.confirmed() ? rootText(assigned).map(t -> m.text() + "\n" + t).orElse(m.text()) : m.text();
			if (!journal.markProcessed(m.eventId(), json.writeValueAsString(s), assigned.clusterId())) {
				status.setRollbackOnly();                                    // another worker got there first
				return 0;
			}
			ClusterService.Assignment[] clusterRef = { assigned };
			CandidateResult result = candidates.candidates(new CandidateInput(m.guildId(), m.channelId(), m.threadId(), m.authorId(),
					matchText, m.mentionedUsers(), m.mentionedRoles(), m.mentionsEveryone(), s.eventType(), meaning));
			// Members whose rules matched but who can't open the channel (V-AUTH-02..04): counted so live checks can tell
			// "blocked by permissions" apart from "nothing matched".
			meters.counter("attention.candidates.no_access").increment(result.denied());
			meters.counter("attention.candidates.selected").increment(result.selected().size() + result.overflow().size());
			java.util.Set<Long> alreadyNotified = java.util.Set.of();
			if (edit) {
				// An edit escalates when, compared with the previous version of the same message, urgency rose by ≥ 0.2
				// or it became an incident/security alert (the cluster may differ when the type changed).
				var prev = journal.previousUrgencyAndSeverity(m.messageId(), m.revision());
				boolean severeNow = EventSignals.SEVERE.contains(s.eventType());
				if (prev.isPresent() && (s.urgency() >= prev.get()[0] + 0.2 || (severeNow && prev.get()[1] == 0))) {
					clusterRef[0] = assigned.withEscalation(true);
				}
				delivery.cancelSuperseded(m.messageId(), m.eventId());        // F5: an unsent DM for an older revision is replaced
				alreadyNotified = delivery.notifiedAbout(m.messageId());
			}
			int written = 0;
			java.util.Set<Long> inConversation = assigned.confirmed() ? assigned.reporters() : java.util.Set.of();
			// DEV-19: everyone up to the ceiling is decided the same way; DMs past the first 200 go out in later batches.
			for (int i = 0; i < result.selected().size(); i++) {
				Candidate c = result.selected().get(i);
				if (inConversation.contains(c.userId())) {
					continue;                                                // they reported it; no need to tell them
				}
				int batch = CandidateEngine.batch(i);
				written += decideFor(m, s, clusterRef[0], c, false, batch, alreadyNotified.contains(c.userId()), null, batch == 0 ? pending : null);
			}
			meters.counter("attention.candidates.overflow").increment(result.overflow().size());
			for (Candidate c : result.overflow()) {
				if (inConversation.contains(c.userId())) {
					continue;
				}
				written += decideFor(m, s, clusterRef[0], c, true, 0, alreadyNotified.contains(c.userId()), null, null);
			}
			// P64: members whose own rules matched but who can't open the channel hear about it only if an admin shared
			// this channel's urgent alerts with one of their roles — and then only as a summary.
			// DEV-04: sharing covers the channel and its public threads, never a private (or unknown) thread inside it.
			boolean shareable = m.threadId() == null || access.threadPublic(m.guildId(), m.threadId()).orElse(false);
			if (shareable && !result.noAccess().isEmpty()) {
				java.util.Set<Long> shared = guilds.shareRoles(m.guildId(), m.channelId());
				if (!shared.isEmpty()) {
					for (Candidate c : result.noAccess()) {
						Optional<Long> role = access.roleIds(m.guildId(), c.userId()).stream().filter(shared::contains).sorted().findFirst();
						if (role.isPresent()) {
							written += decideFor(m, s, clusterRef[0], c, false, 0, alreadyNotified.contains(c.userId()), role.get(), null);
						}
					}
				}
			}
			return written;
		});
		if (pending != null && !pending.isEmpty()) {
			scheduleCloseCalls(m, pending);
		}
		meters.timer("attention.pipeline.decide").record(Duration.between(started, Instant.now()));
		return n == null ? 0 : n;
	}

	/**
	 * @param sharedRole non-null for a member without access reached through admin-approved sharing (P64)
	 * @param pending    where close calls are collected (P69); null when Jev may not judge them for this message (and for
	 *                   later batches: they get the rules' outcome)
	 * @param batch      DEV-19: 0 for the first 200 members; a DM for batch k waits k minutes
	 */
	private int decideFor(JournaledMessage m, EventSignals s, ClusterService.Assignment cluster, Candidate c, boolean overflow,
			int batch, boolean alreadyNotified, Long sharedRole, List<Pending> pending) {
		Optional<Enrollment> enrollment = enrollments.find(m.guildId(), c.userId());
		if (enrollment.isEmpty()) {
			return 0;
		}
		Enrollment e = enrollment.get();
		double relevance = 0, explicit = 0;
		for (Candidate.Match match : c.matches()) {
			relevance = Math.max(relevance, switch (match.reason()) {
				case MENTIONED, CUSTOM_NOTIFY -> 1.0;
				case TOPIC, KEYWORD, ROLE_MENTIONED, CHANNEL_HIGH, CUSTOM_RULE, CUSTOM_KIND, CUSTOM_DIGEST -> 0.8;
				case MEANING -> 0.7;                                          // AI-judged, so a little below a word match (P68)
				case EVERYONE_MENTIONED -> 0.3;
				default -> 0;
			});
			explicit = Math.max(explicit, switch (match.reason()) {
				case ALWAYS_KEYWORD, CUSTOM_NOTIFY -> 1.0;
				case KEYWORD, CUSTOM_RULE -> 0.8;
				case EVENT_TYPE, CHANNEL_HIGH, CUSTOM_KIND, CUSTOM_DIGEST -> 0.6;   // choices the member made explicitly (a followed kind)
				default -> 0;
			});
		}
		// For a critical event (incident/security, urgency ≥ 0.9) in a category the member explicitly follows, that choice is
		// the relevance: they asked to be told about outages.
		boolean critical = EventSignals.SEVERE.contains(s.eventType()) && s.urgency() >= 0.9;
		if (critical && c.has(Reason.EVENT_TYPE)) {
			relevance = Math.max(relevance, 0.8);
		}
		Instant now = Instant.now();
		// A request or task addressed to specific people is their action, not a bystander's (it can still reach them
		// through the inbox or digest, just not as an interruption driven by actionability).
		double actionability = s.actionability();
		boolean addressedToOthers = !m.mentionedUsers().isEmpty() && !m.mentionedUsers().contains(c.userId())
				&& ("DIRECT_REQUEST".equals(s.eventType()) || "TASK".equals(s.eventType()));
		if (addressedToOthers) {
			actionability = Math.min(actionability, 0.3);
		}
		DecisionInput in = new DecisionInput(s.eventType(), s.urgency(), actionability, s.confidence(), relevance, explicit,
				Math.max(0, Duration.between(m.createdAt().toInstant(), now).toSeconds() / 60.0), m.backfill(), cluster.escalation(),
				e.status().name(), true, false, always(c), c.has(Reason.MENTIONED), e.skipNativePings(),
				QuietHours.inside(e.quietStart(), e.quietEnd(), e.timezone(), now),
				cooldownActive(m.guildId(), c.userId(), cluster.clusterId()), hourlyCapReached(m.guildId(), c.userId(), e.hourlyCap()),
				e.deliveryMode().name());
		DecisionResult r = table.decide(in);
		Outcome outcome = r.outcome();
		List<String> reasons = new ArrayList<>(r.reasons());
		// P69: a close call waits in the digest (never lost) while Jev is asked, after this transaction commits.
		boolean hold = pending != null && !alreadyNotified && table.closeCall(in, understanding.closeCallBand());
		if (hold) {
			outcome = Outcome.DIGEST;
		}
		// DEV-28: a rule the member set to "only in my digest" never causes a DM by itself; a critical alert, an always-notify
		// setting or a mention still does.
		if (outcome == Outcome.IMMEDIATE && c.has(Reason.CUSTOM_DIGEST) && !critical && !always(c) && !c.has(Reason.MENTIONED)) {
			outcome = Outcome.DIGEST;
			c.matches().stream().filter(x -> x.reason() == Reason.CUSTOM_DIGEST).findFirst()
					.ifPresent(x -> reasons.add("RULE_DIGEST_ONLY:" + x.detail()));
		}
		if (overflow && (outcome == Outcome.IMMEDIATE || outcome == Outcome.DIGEST)) {
			outcome = Outcome.INBOX;                                           // V-AUTH-06
			reasons.add("CANDIDATE_OVERFLOW");
		}
		if (outcome == Outcome.DROP) {
			return 0;
		}
		// F5: the member already got a DM about this message. Re-notify only if it escalated; otherwise update the inbox.
		boolean update = false;
		if (alreadyNotified && outcome != Outcome.SUPPRESS) {
			if (outcome == Outcome.IMMEDIATE && cluster.escalation()) {
				update = true;
			}
			else {
				outcome = Outcome.INBOX;
				reasons.add("EDIT_ALREADY_NOTIFIED");
			}
		}
		boolean deferred = batch > 0 && outcome == Outcome.IMMEDIATE;
		if (deferred) {
			reasons.add("CANDIDATE_BATCH:" + (batch + 1));
		}
		if (cluster.confirmed()) {
			reasons.add("CORROBORATED:" + cluster.reporters().size());
		}
		if (sharedRole != null) {
			if (outcome != Outcome.IMMEDIATE) {
				return 0;                                                      // only urgent alerts are shared; no inbox/digest for a hidden channel
			}
			reasons.add("SHARED_ALERT:" + sharedRole);
		}
		c.matches().forEach(match -> reasons.add(match.toString()));
		if (sharedRole != null) {
			List<String> safe = app.attention.candidates.SharedAlerts.safeReasons(reasons);        // DEV-04: never name what matched the hidden text
			reasons.clear();
			reasons.addAll(safe);
		}
		List<String> extras = List.copyOf(reasons.subList(r.reasons().size(), reasons.size()));
		if (hold) {
			reasons.add("AI_CLOSE_CALL_PENDING");
		}
		Map<String, Object> components = new LinkedHashMap<>();
		components.put("R", relevance);
		components.put("U", s.urgency());
		components.put("A", actionability);
		components.put("X", explicit);
		components.put("C", s.confidence());
		components.put("event_type", s.eventType());
		UUID decisionId = jdbc.sql("""
				insert into decision (event_id, guild_id, user_id, cluster_id, outcome, score, components, reason_codes, policy_version, model_version)
				values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?) on conflict (event_id, user_id) do nothing returning decision_id""")
				.params(m.eventId(), m.guildId(), c.userId(), cluster.clusterId(), outcome.name(), r.score(),
						json.writeValueAsString(components), reasons.toArray(String[]::new), table.policyVersion(), modelVersion(s, c.has(Reason.MEANING)))
				.query(UUID.class).optional().orElse(null);
		if (decisionId == null) {
			return 0;
		}
		if (hold) {
			pending.add(new Pending(decisionId, c.userId(), closeCallLabel(c), in, extras, components, cluster.clusterId(), e.hourlyCap(),
					critical || always(c) ? 0 : 1));
			return 1;
		}
		meters.counter("attention.decisions", "outcome", outcome.name()).increment();
		if (outcome == Outcome.IMMEDIATE) {
			delivery.enqueue(decisionId, m.eventId(), m.guildId(), c.userId(), critical || always(c) ? 0 : 1,
					sharedRole != null ? "SHARED" : update ? "UPDATE" : "DM", BATCH_GAP.multipliedBy(batch));
			if (deferred) {
				meters.counter("attention.candidates.deferred").increment();
			}
		}
		return 1;
	}

	/** Which model shaped this decision: Jev's second opinion, or a rule-based one Jev judged ("…+jev", a meaning match). */
	private static String modelVersion(EventSignals s, boolean jevMatched) {
		return jevMatched && !s.source().startsWith("model:") ? s.source() + "+jev" : s.source();
	}

	/** DEV-19: how much longer each later batch of a large fan-out waits, so one message never sends hundreds of DMs at once. */
	static final Duration BATCH_GAP = Duration.ofMinutes(1);

	/** Jev's "now" probability at or above this moves a close call up to a DM; at or below the other, down to the digest. */
	static final double CLOSE_CALL_NOW = 0.8, CLOSE_CALL_LATER = 0.2;

	/** A member held in the digest while Jev judges their close call (P69). */
	private record Pending(UUID decisionId, long userId, String label, DecisionInput in, List<String> extras, Map<String, Object> components,
			UUID clusterId, int hourlyCap, int priority) {
	}

	/**
	 * P69: one Jev call for this message's close calls (outside any transaction), then each held member is decided again
	 * with Jev's answer — cooldown and hourly cap re-read, quiet hours and delivery mode still applied — and gets the DM if
	 * that's the outcome. No answer (Jev failed, over a limit, beyond 5 labels) means the rules' own outcome.
	 */
	/**
	 * DEV-16: Jev is asked on the close-call workers, so a slow answer never holds up the next message on this lane. If they
	 * are busy, the held members get the rules' outcome at once, without Jev; if a settle is lost, the digest falls back to
	 * the rules' outcome after 2 minutes (DecisionQueries.pendingDigest).
	 */
	private void scheduleCloseCalls(JournaledMessage m, List<Pending> pending) {
		if (closeCallWorkers == null) {
			settleCloseCalls(m, pending, true);
			return;
		}
		try {
			closeCallWorkers.execute(() -> {
				try {
					settleCloseCalls(m, pending, true);
				}
				catch (RuntimeException e) {
					log.warn("Close call for event {} not settled; the digest keeps the rules' outcome", m.eventId(), e);
				}
			});
		}
		catch (java.util.concurrent.RejectedExecutionException busy) {
			meters.counter("attention.model.close_calls.skipped").increment();
			settleCloseCalls(m, pending, false);                                     // rules' outcome, no Jev, no waiting
		}
	}

	private void settleCloseCalls(JournaledMessage m, List<Pending> pending, boolean askJev) {
		Map<String, Double> now = askJev ? understanding.closeCalls(m.guildId(), m.text(), pending.stream().map(Pending::label).toList()) : Map.of();
		tx.executeWithoutResult(status -> {
			// An edit or delete that arrived meanwhile decides again on its own; this revision's held members stay in the digest.
			boolean superseded = jdbc.sql("select exists (select 1 from source_event where message_id = ? and revision > ?)")
					.params(m.messageId(), m.revision()).query(Boolean.class).single();
			for (Pending p : pending) {
				Double yes = superseded ? null : now.get(p.label());
				DecisionTable.Nudge nudge = yes == null ? DecisionTable.Nudge.NONE
						: yes >= CLOSE_CALL_NOW ? DecisionTable.Nudge.UP : yes <= CLOSE_CALL_LATER ? DecisionTable.Nudge.DOWN : DecisionTable.Nudge.NONE;
				DecisionInput in = withLimits(p.in(), cooldownActive(m.guildId(), p.userId(), p.clusterId()),
						hourlyCapReached(m.guildId(), p.userId(), p.hourlyCap()));
				DecisionResult r = table.decide(in, nudge, understanding.closeCallBand());
				Outcome outcome = superseded ? Outcome.DIGEST : r.outcome();
				List<String> reasons = new ArrayList<>(r.reasons());
				reasons.addAll(p.extras());
				Map<String, Object> components = new LinkedHashMap<>(p.components());
				if (yes != null) {
					components.put("AI_now", yes);
				}
				// Jev's answer was used: a rule-based decision says so ("rules+jev"), so "Why?" doesn't claim no AI was involved.
				int updated = jdbc.sql("""
						update decision set outcome = ?, score = ?, reason_codes = ?, components = ?::jsonb,
						       model_version = case when ? and model_version not like 'model:%' and model_version not like '%+jev'
						                            then model_version || '+jev' else model_version end
						where decision_id = ? and 'AI_CLOSE_CALL_PENDING' = any(reason_codes) and digested_at is null""")
						.params(outcome.name(), r.score(), reasons.toArray(String[]::new), json.writeValueAsString(components), yes != null,
								p.decisionId())
						.update();
				if (updated == 0) {
					continue;
				}
				meters.counter("attention.decisions", "outcome", outcome.name()).increment();
				if (outcome == Outcome.IMMEDIATE) {
					delivery.enqueue(p.decisionId(), m.eventId(), m.guildId(), p.userId(), p.priority(), "DM");
				}
			}
		});
	}

	private static DecisionInput withLimits(DecisionInput in, boolean cooldownActive, boolean hourlyCapReached) {
		return new DecisionInput(in.eventType(), in.urgency(), in.actionability(), in.confidence(), in.relevance(), in.explicit(), in.ageMinutes(),
				in.backfill(), in.escalation(), in.enrollment(), in.canView(), in.ruleNever(), in.ruleAlways(), in.nativelyPinged(),
				in.skipNativePings(), in.inQuietHours(), cooldownActive, hourlyCapReached, in.deliveryMode());
	}

	/** Why this member would hear about the message, in words Jev can judge; never who they are. */
	static String closeCallLabel(Candidate c) {
		// Strongest match; equal strengths are settled by the fixed order of reasons, so the label (and Jev's answer) is stable.
		Candidate.Match top = c.matches().stream().min(java.util.Comparator.comparingDouble((Candidate.Match x) -> -x.reason().strength)
				.thenComparingInt(x -> x.reason().ordinal())).orElseThrow();
		String d = top.detail() == null ? "" : top.detail();
		return switch (top.reason()) {
			case ALWAYS_KEYWORD, KEYWORD -> "the word “" + d + "”";
			case CUSTOM_NOTIFY, CUSTOM_RULE, CUSTOM_DIGEST -> "their alert “" + d + "”";
			case TOPIC -> "the topic “" + d + "”";
			case CUSTOM_KIND, MEANING -> "“" + d + "”";
			case EVENT_TYPE -> "“" + app.attention.profile.EventTypes.LABELS.getOrDefault(d, d) + "”";
			case MENTIONED -> "messages that mention them";
			case ROLE_MENTIONED -> "messages that mention a role they have";
			case CHANNEL_HIGH -> "everything important in this channel";
			case EVERYONE_MENTIONED -> "@everyone announcements";
		};
	}

	/** What members of this server follow (topics, their own kinds), most-followed first; only when Jev may be asked. */
	private List<Understanding.Interest> interests(JournaledMessage m) {
		if ("DELETE".equals(m.op()) || m.backfill() || !understanding.decisionsAvailable(m.guildId())) {
			return List.of();
		}
		return candidates.interests(m.guildId()).stream().map(i -> new Understanding.Interest(i.key(), i.label(), i.hints())).toList();
	}

	/** The first report's understanding, raised to full urgency because several people confirmed it. */
	private EventSignals confirmedSignals(ClusterService.Assignment a, EventSignals own) {
		EventSignals root = a.rootEventId() == null ? null : jdbc.sql("select signals::text from source_event where event_id = ? and signals is not null")
				.param(a.rootEventId()).query(String.class).optional().map(j -> json.readValue(j, EventSignals.class)).orElse(null);
		String type = root != null ? root.eventType() : a.clusterType();
		java.util.List<String> topics = new java.util.ArrayList<>(own.topics());
		if (root != null) {
			root.topics().stream().filter(t -> !topics.contains(t)).forEach(topics::add);
		}
		double significance = root != null ? root.significance() : own.significance();
		return new EventSignals(type, topics, 1.0, Math.max(own.actionability(), root != null ? root.actionability() : 0),
				Math.max(significance, own.significance()), Math.max(0.8, own.confidence()), own.source() + "+crowd");
	}

	private java.util.Optional<String> rootText(ClusterService.Assignment a) {
		return a.rootEventId() == null ? java.util.Optional.empty() : journal.find(a.rootEventId()).map(JournaledMessage::text);
	}

	/** An always-notify keyword or the member's own "notify me right away" rule. */
	private static boolean always(Candidate c) {
		return c.has(Reason.ALWAYS_KEYWORD) || c.has(Reason.CUSTOM_NOTIFY);
	}

	/**
	 * V-DEC-05: this member was actually pushed (or is about to be) about the same cluster within the cooldown.
	 * Counts real deliveries, not decisions: a DM that was cancelled (superseded by an edit, source deleted,
	 * access revoked) or failed must not stop the replacement.
	 */
	private boolean cooldownActive(long guildId, long userId, UUID clusterId) {
		return jdbc.sql("""
				select exists (select 1 from delivery_outbox o join decision d using (decision_id)
				               where o.guild_id = ? and o.user_id = ? and d.cluster_id = ?
				               and o.status in ('PENDING', 'SENDING', 'SENT') and o.created_at > now() - make_interval(mins => ?))""")
				.params(guildId, userId, clusterId, table.policyCooldownMinutes()).query(Boolean.class).single();
	}

	/** V-DEC-06: real pushes (sent or queued) to this member in the last hour reached their cap. */
	private boolean hourlyCapReached(long guildId, long userId, int cap) {
		return jdbc.sql("""
				select count(*) from delivery_outbox where guild_id = ? and user_id = ?
				and status in ('PENDING', 'SENDING', 'SENT') and created_at > now() - interval '1 hour'""")
				.params(guildId, userId).query(Long.class).single() >= cap;
	}
}
