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
	private final JsonMapper json = JsonMapper.builder().build();

	AttentionEngine(Understanding understanding, ClusterService clusters, CandidateEngine candidates, DecisionTable table,
			EnrollmentService enrollments, DeliveryService delivery, JournalReader journal, JdbcClient jdbc, TransactionTemplate tx,
			MeterRegistry meters) {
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
			EventSignals s = signals;
			ClusterService.Assignment cluster = clusters.assign(m, s);
			if (!journal.markProcessed(m.eventId(), json.writeValueAsString(s), cluster.clusterId())) {
				status.setRollbackOnly();                                    // another worker got there first
				return 0;
			}
			CandidateResult result = candidates.candidates(new CandidateInput(m.guildId(), m.channelId(), m.threadId(), m.authorId(),
					m.text(), m.mentionedUsers(), m.mentionedRoles(), m.mentionsEveryone(), s.eventType()));
			java.util.Set<Long> alreadyNotified = java.util.Set.of();
			if (edit) {
				delivery.cancelSuperseded(m.messageId(), m.eventId());        // F5: an unsent DM for an older revision is replaced
				alreadyNotified = delivery.notifiedAbout(m.messageId());
			}
			int written = 0;
			for (Candidate c : result.selected()) {
				written += decideFor(m, s, cluster, c, false, alreadyNotified.contains(c.userId()));
			}
			for (Candidate c : result.overflow()) {
				written += decideFor(m, s, cluster, c, true, alreadyNotified.contains(c.userId()));
			}
			return written;
		});
		meters.timer("attention.pipeline.decide").record(Duration.between(started, Instant.now()));
		return n == null ? 0 : n;
	}

	private int decideFor(JournaledMessage m, EventSignals s, ClusterService.Assignment cluster, Candidate c, boolean overflow,
			boolean alreadyNotified) {
		Optional<Enrollment> enrollment = enrollments.find(m.guildId(), c.userId());
		if (enrollment.isEmpty()) {
			return 0;
		}
		Enrollment e = enrollment.get();
		double relevance = 0, explicit = 0;
		for (Candidate.Match match : c.matches()) {
			relevance = Math.max(relevance, switch (match.reason()) {
				case MENTIONED -> 1.0;
				case TOPIC, KEYWORD, ROLE_MENTIONED, CHANNEL_HIGH -> 0.8;
				case EVERYONE_MENTIONED -> 0.3;
				default -> 0;
			});
			explicit = Math.max(explicit, switch (match.reason()) {
				case ALWAYS_KEYWORD -> 1.0;
				case KEYWORD -> 0.8;
				case EVENT_TYPE -> 0.6;
				default -> 0;
			});
		}
		Instant now = Instant.now();
		DecisionInput in = new DecisionInput(s.eventType(), s.urgency(), s.actionability(), s.confidence(), relevance, explicit,
				Math.max(0, Duration.between(m.createdAt().toInstant(), now).toSeconds() / 60.0), m.backfill(), cluster.escalation(),
				e.status().name(), true, false, c.has(Reason.ALWAYS_KEYWORD), c.has(Reason.MENTIONED), e.skipNativePings(),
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
		c.matches().forEach(match -> reasons.add(match.toString()));
		Map<String, Object> components = new LinkedHashMap<>();
		components.put("R", relevance);
		components.put("U", s.urgency());
		components.put("A", s.actionability());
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
			boolean critical = EventSignals.SEVERE.contains(s.eventType()) && s.urgency() >= 0.9;
			delivery.enqueue(decisionId, m.eventId(), m.guildId(), c.userId(), critical || c.has(Reason.ALWAYS_KEYWORD) ? 0 : 1,
					update ? "UPDATE" : "DM");
		}
		return 1;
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
