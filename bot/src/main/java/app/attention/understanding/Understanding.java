package app.attention.understanding;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.profile.EventTypes;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Message understanding (blueprint §6.3): rules always; the optional model only when it can help and is allowed —
 * the server admin enabled it (V-AI-01), rule confidence is low, the circuit breaker is closed (F14) and the
 * server's per-minute budget isn't used up (V-AI-07). Any model problem silently falls back to the rules.
 */
@Service
public class Understanding {

	private static final Logger log = LoggerFactory.getLogger(Understanding.class);

	private final SignalClassifier rules;
	private final ObjectProvider<DecisionModel> model;
	private final ModelProperties props;
	private final GuildService guilds;
	private final MeterRegistry meters;
	private final CircuitBreaker breaker;
	private final Map<Long, Budget> budgets = new ConcurrentHashMap<>();

	Understanding(SignalClassifier rules, ObjectProvider<DecisionModel> model, ModelProperties props, GuildService guilds,
			MeterRegistry meters) {
		this.rules = rules;
		this.model = model;
		this.props = props;
		this.guilds = guilds;
		this.meters = meters;
		this.breaker = CircuitBreaker.standard();
		meters.gauge("attention.model.breaker_open", breaker, b -> b.state() == CircuitBreaker.State.CLOSED ? 0 : 1);
	}

	/** Rule-only signals (cheap; used to pick a lane). */
	public EventSignals rulesOnly(String text, boolean mentionsSomeone) {
		return rules.classify(text, mentionsSomeone);
	}

	public EventSignals understand(long guildId, String text, boolean mentionsSomeone) {
		EventSignals r = rules.classify(text, mentionsSomeone);
		DecisionModel m = model.getIfAvailable();
		if (m == null || !props.enabled() || r.confidence() >= props.minRuleConfidence() || text == null || text.isBlank()) {
			return r;
		}
		if (!guilds.activePolicy(guildId).map(GuildPolicy::allowModel).orElse(false)) {
			return r;
		}
		if (!budgets.computeIfAbsent(guildId, g -> new Budget(props.callsPerMinutePerGuild())).take()) {
			meters.counter("attention.model.calls", "result", "BUDGET").increment();
			return r;
		}
		if (!breaker.allow()) {
			meters.counter("attention.model.calls", "result", "BREAKER_OPEN").increment();
			return r;
		}
		try {
			DecisionModel.ModelSignals s = m.evaluate(new DecisionModel.ModelRequest(Redactor.redact(text), allowedTypes()), props.timeout());
			breaker.record(true);
			meters.counter("attention.model.calls", "result", "OK").increment();
			return combine(r, s);
		}
		catch (DecisionModel.ModelUnavailable e) {
			breaker.record(false);
			meters.counter("attention.model.calls", "result", "FAILED").increment();
			log.debug("Model unavailable ({}); using rules", e.getMessage());
			return r;
		}
	}

	/**
	 * V-AI-06: when the rules were fairly sure it's an incident or security alert and the model calls it something
	 * calmer, keep the severe type (missing an outage costs more than one extra notification) with lower confidence.
	 */
	static EventSignals combine(EventSignals r, DecisionModel.ModelSignals s) {
		boolean ruleSevere = EventSignals.SEVERE.contains(r.eventType()) && r.confidence() >= 0.75;
		boolean modelSevere = EventSignals.SEVERE.contains(s.eventType());
		String source = "model:" + s.modelVersion();
		if (ruleSevere && !modelSevere) {
			return new EventSignals(r.eventType(), r.topics(), Math.max(r.urgency(), s.urgency()), Math.max(r.actionability(), s.actionability()),
					r.significance(), Math.max(0, r.confidence() - 0.1), source);
		}
		double significance = r.eventType().equals(s.eventType()) ? r.significance() : SignalClassifier.significance(s.eventType());
		return new EventSignals(s.eventType(), r.topics(), s.urgency(), s.actionability(), significance, s.confidence(), source);
	}

	static List<String> allowedTypes() {
		List<String> types = new ArrayList<>(EventTypes.LABELS.keySet());
		types.add("OTHER");
		return types;
	}

	CircuitBreaker.State breakerState() {
		return breaker.state();
	}

	/** The breaker and budgets live in memory; tests reset them. */
	void reset() {
		breaker.reset();
		budgets.clear();
	}

	/** Per-server token bucket refilled every minute. */
	private static final class Budget {
		private final int perMinute;
		private int left;
		private Instant windowStart = Instant.now();

		Budget(int perMinute) {
			this.perMinute = perMinute;
			this.left = perMinute;
		}

		synchronized boolean take() {
			Instant now = Instant.now();
			if (Duration.between(windowStart, now).toSeconds() >= 60) {
				windowStart = now;
				left = perMinute;
			}
			if (left <= 0) {
				return false;
			}
			left--;
			return true;
		}
	}
}
