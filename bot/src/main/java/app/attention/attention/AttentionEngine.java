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
	private final JsonMapper json = JsonMapper.builder().build();

	AttentionEngine(Understanding understanding, ClusterService clusters, CandidateEngine candidates, DecisionTable table,
			EnrollmentService enrollments, DeliveryService delivery, JournalReader journal, JdbcClient jdbc, TransactionTemplate tx,
			MeterRegistry meters, app.attention.guild.GuildService guilds, app.attention.authorization.MemberAccess access) {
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
		// Understanding may call an external model (≤ timeout), so it runs before the transaction, never inside it.
		EventSignals signals = "DELETE".equals(m.op()) ? null
				: understanding.understand(m.guildId(), m.text() == null ? "" : m.text(), !m.mentionedUsers().isEmpty());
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
					matchText, m.mentionedUsers(), m.mentionedRoles(), m.mentionsEveryone(), s.eventType()));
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
			for (Candidate c : result.selected()) {
				if (inConversation.contains(c.userId())) {
					continue;                                                // they reported it; no need to tell them
				}
				written += decideFor(m, s, clusterRef[0], c, false, alreadyNotified.contains(c.userId()), null);
			}
			for (Candidate c : result.overflow()) {
				if (inConversation.contains(c.userId())) {
					continue;
				}
				written += decideFor(m, s, clusterRef[0], c, true, alreadyNotified.contains(c.userId()), null);
			}
			// P64: members whose own rules matched but who can't open the channel hear about it only if an admin shared
			// this channel's urgent alerts with one of their roles — and then only as a summary.
			if (!result.noAccess().isEmpty()) {
				java.util.Set<Long> shared = guilds.shareRoles(m.guildId(), m.channelId());
				if (!shared.isEmpty()) {
					for (Candidate c : result.noAccess()) {
						Optional<Long> role = access.roleIds(m.guildId(), c.userId()).stream().filter(shared::contains).sorted().findFirst();
						if (role.isPresent()) {
							written += decideFor(m, s, clusterRef[0], c, false, alreadyNotified.contains(c.userId()), role.get());
						}
					}
				}
			}
			return written;
		});
		meters.timer("attention.pipeline.decide").record(Duration.between(started, Instant.now()));
		return n == null ? 0 : n;
	}

	/** @param sharedRole non-null for a member without access reached through admin-approved sharing (P64) */
	private int decideFor(JournaledMessage m, EventSignals s, ClusterService.Assignment cluster, Candidate c, boolean overflow,
			boolean alreadyNotified, Long sharedRole) {
		Optional<Enrollment> enrollment = enrollments.find(m.guildId(), c.userId());
		if (enrollment.isEmpty()) {
			return 0;
		}
		Enrollment e = enrollment.get();
		double relevance = 0, explicit = 0;
		for (Candidate.Match match : c.matches()) {
			relevance = Math.max(relevance, switch (match.reason()) {
				case MENTIONED, CUSTOM_NOTIFY -> 1.0;
				case TOPIC, KEYWORD, ROLE_MENTIONED, CHANNEL_HIGH, CUSTOM_RULE, CUSTOM_KIND -> 0.8;
				case EVERYONE_MENTIONED -> 0.3;
				default -> 0;
			});
			explicit = Math.max(explicit, switch (match.reason()) {
				case ALWAYS_KEYWORD, CUSTOM_NOTIFY -> 1.0;
				case KEYWORD, CUSTOM_RULE -> 0.8;
				case EVENT_TYPE, CHANNEL_HIGH, CUSTOM_KIND -> 0.6;            // choices the member made explicitly (a followed kind)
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
						json.writeValueAsString(components), reasons.toArray(String[]::new), table.policyVersion(), s.source())
				.query(UUID.class).optional().orElse(null);
		if (decisionId == null) {
			return 0;
		}
		meters.counter("attention.decisions", "outcome", outcome.name()).increment();
		if (outcome == Outcome.IMMEDIATE) {
			delivery.enqueue(decisionId, m.eventId(), m.guildId(), c.userId(), critical || always(c) ? 0 : 1,
					sharedRole != null ? "SHARED" : update ? "UPDATE" : "DM");
		}
		return 1;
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
