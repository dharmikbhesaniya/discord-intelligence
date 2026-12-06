package app.attention.attention;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * The decision table of docs/plan/README.md §4, exactly: decimal arithmetic, HALF_UP to 3 decimals before any
 * comparison. Must reproduce bot/contracts/golden/decision-cases.json (contract test). Pure and deterministic.
 */
@Component
public class DecisionTable {

	private final Policy p;

	public DecisionTable(Policy policy) {
		this.p = policy;
	}

	public DecisionResult decide(DecisionInput in) {
		List<String> reasons = new ArrayList<>();
		BigDecimal u = dec(in.urgency()), a = dec(in.actionability()), c = dec(in.confidence()), r = dec(in.relevance()),
				x = dec(in.explicit());
		boolean critical = p.criticalTypes.contains(in.eventType()) && u.compareTo(p.criticalMinUrgency) >= 0;

		// Part 1 — base outcome, first match wins
		if (!"OPTED_IN".equals(in.enrollment()) || !in.canView()) {
			return new DecisionResult(Outcome.DROP, null, List.of("DROP_NOT_ELIGIBLE"));
		}
		BigDecimal raw = p.wRelevance.multiply(r).add(p.wUrgencyOrAction.multiply(u.max(a))).add(p.wExplicit.multiply(x));
		BigDecimal score = raw.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(3, RoundingMode.HALF_UP);
		if (in.ruleNever()) {
			return new DecisionResult(Outcome.SUPPRESS, score, List.of("RULE_NEVER"));
		}
		if (in.nativelyPinged() && in.skipNativePings()) {
			return new DecisionResult(Outcome.SUPPRESS, score, List.of("NATIVE_PING_DUPLICATE"));
		}
		boolean forced = in.ruleAlways();
		BigDecimal sig = p.significance.getOrDefault(in.eventType(), p.lowSignificanceMax);
		if (!forced && sig.compareTo(p.lowSignificanceMax) <= 0 && score.compareTo(p.lowSignificanceCap) > 0) {
			score = p.lowSignificanceCap.setScale(3, RoundingMode.HALF_UP);
			reasons.add("LOW_SIGNIFICANCE_CAP");
		}
		Outcome outcome;
		if (forced) {
			outcome = Outcome.IMMEDIATE;
			reasons.add("RULE_ALWAYS");
		}
		else if (score.compareTo(p.immediate) >= 0) {
			outcome = Outcome.IMMEDIATE;
			reasons.add("SCORE_IMMEDIATE");
		}
		else if (score.compareTo(p.digest) >= 0) {
			outcome = Outcome.DIGEST;
			reasons.add("SCORE_DIGEST");
		}
		else if (score.compareTo(p.inbox) >= 0) {
			outcome = Outcome.INBOX;
			reasons.add("SCORE_INBOX");
		}
		else {
			outcome = Outcome.SUPPRESS;
			reasons.add("SCORE_SUPPRESS");
		}

		// Part 1b — relevance floors (policy v2): lift SUPPRESS/INBOX for explicit matches; never a push, never for chatter
		if ((outcome == Outcome.SUPPRESS || outcome == Outcome.INBOX) && sig.compareTo(p.lowSignificanceMax) > 0) {
			if (r.compareTo(p.floorDigestMinRelevance) >= 0 && x.compareTo(p.floorDigestMinExplicit) >= 0) {
				outcome = Outcome.DIGEST;
				reasons.add("RELEVANCE_FLOOR_DIGEST");
			}
			else if (outcome == Outcome.SUPPRESS && r.max(x).compareTo(p.floorInboxMinMatch) >= 0) {
				outcome = Outcome.INBOX;
				reasons.add("RELEVANCE_FLOOR_INBOX");
			}
		}

		// Part 2 — downgrades, in order, only while IMMEDIATE
		if (outcome == Outcome.IMMEDIATE) {
			String mode = in.deliveryMode();
			String downgrade = null;
			if (c.compareTo(p.minConfidenceImmediate) < 0 && !forced) {
				downgrade = "LOW_CONFIDENCE_DEFERRED";
			}
			else if (in.backfill() || dec(in.ageMinutes()).compareTo(p.backfillMaxAgeMinutes) > 0) {
				downgrade = "BACKFILL_DEFERRED";
			}
			else if (in.inQuietHours() && !critical) {
				downgrade = "QUIET_HOURS_DEFERRED";
			}
			else if (in.cooldownActive() && !in.escalation()) {
				downgrade = "COOLDOWN_MERGED";
			}
			else if (in.hourlyCapReached() && !critical) {
				downgrade = "HOURLY_CAP_DEFERRED";
			}
			else if (("IMPORTANT_ONLY".equals(mode) && !(critical || forced)) || ("DIGEST_ONLY".equals(mode) && !critical)) {
				downgrade = "DELIVERY_MODE_DEFERRED";
			}
			if (downgrade != null) {
				outcome = Outcome.DIGEST;
				reasons.add(downgrade);
			}
		}

		// Part 3 — quiet mode
		if ("QUIET".equals(in.deliveryMode()) && (outcome == Outcome.IMMEDIATE || outcome == Outcome.DIGEST)) {
			outcome = Outcome.INBOX;
			reasons.add("QUIET_MODE_INBOX");
		}
		return new DecisionResult(outcome, score, List.copyOf(reasons));
	}

	public int policyVersion() {
		return p.version;
	}

	public int policyCooldownMinutes() {
		return p.cooldownMinutes;
	}

	private static BigDecimal dec(double v) {
		return BigDecimal.valueOf(v);
	}
}
