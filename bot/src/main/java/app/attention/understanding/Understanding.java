package app.attention.understanding;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.profile.EventTypes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Message understanding (blueprint §6.3): rules always; Jev, the decision model, only where the rules are unsure and only
 * when allowed — the server admin enabled AI (V-AI-01), the circuit breaker is closed (F14), and neither the per-minute
 * budget (V-AI-07) nor the day's limit (P69) is used up. One Jev call per message carries only the questions needed:
 * the kind of message when rule confidence is low, and "is it about X?" for what members follow. Any model problem
 * silently falls back to the rules.
 */
@Service
public class Understanding {

	/** Something members follow (a topic or one of their own kinds). Never says who follows it. */
	public record Interest(String key, String label, List<String> hints) {
	}

	/** @param meaning keys of interests Jev says the message is about (without their words) */
	public record Understood(EventSignals signals, Set<String> meaning) {
	}

	/** Shorter messages rarely carry enough meaning to match an interest without its words. */
	static final int MEANING_MIN_CHARS = 20;
	static final int MAX_INTERESTS = 40;
	static final int MAX_MATCHES = 5;
	static final double MIN_MEANING_YES = 0.8;
	/** At most this many close-call questions per message. */
	public static final int MAX_CLOSE_CALLS = 5;

	private final AiHealth health;
	private final SignalClassifier rules;
	private final ObjectProvider<DecisionModel> model;
	private final ModelProperties props;
	private final GuildService guilds;
	private final ModelGate gate;

	Understanding(SignalClassifier rules, ObjectProvider<DecisionModel> model, ModelProperties props, GuildService guilds, ModelGate gate,
			AiHealth health) {
		this.health = health;
		this.rules = rules;
		this.model = model;
		this.props = props;
		this.guilds = guilds;
		this.gate = gate;
	}

	/** Rule-only signals (cheap; used to pick a lane). */
	public EventSignals rulesOnly(String text, boolean mentionsSomeone) {
		return rules.classify(text, mentionsSomeone);
	}

	/** Without interests: rules, plus Jev's second opinion when they're unsure. */
	public EventSignals understand(long guildId, String text, boolean mentionsSomeone) {
		return understand(guildId, text, mentionsSomeone, List.of(), false).signals();
	}

	/**
	 * @param interests most-followed first; at most {@value #MAX_INTERESTS} are asked about
	 * @param backfill  caught-up messages never reach a model (they can't be pushed, and it would cost for nothing)
	 */
	public Understood understand(long guildId, String text, boolean mentionsSomeone, List<Interest> interests, boolean backfill) {
		EventSignals r = rules.classify(text, mentionsSomeone);
		DecisionModel m = model.getIfAvailable();
		if (m == null || backfill || text == null || text.isBlank() || !decisionsAvailable(guildId)) {
			return new Understood(r, Set.of());
		}
		boolean classify = r.confidence() < props.minRuleConfidence();
		List<Interest> asked = props.features().meaningMatch() && text.strip().length() >= MEANING_MIN_CHARS && !"SOCIAL".equals(r.eventType())
				? interests.subList(0, Math.min(MAX_INTERESTS, interests.size())) : List.of();
		if (!classify && asked.isEmpty()) {
			return new Understood(r, Set.of());
		}
		var request = new DecisionModel.UnderstandRequest(Redactor.redact(text), classify ? allowedTypes() : List.of(),
				asked.stream().map(i -> new DecisionModel.InterestQuestion(Redactor.clip(i.label(), 60),
						i.hints().stream().limit(6).map(h -> Redactor.clip(h, 30)).filter(h -> !h.isBlank()).toList())).toList());
		Optional<DecisionModel.Understood> answer = gate.call(guildId, "understand", m.name(), ModelGate.Quota.JEV,
				() -> m.understand(request, props.timeout()));
		if (answer.isEmpty()) {
			return new Understood(r, Set.of());
		}
		EventSignals s = answer.get().signals().map(sig -> combine(r, sig)).orElse(r);
		if ("SOCIAL".equals(s.eventType())) {
			return new Understood(s, Set.of());
		}
		List<Double> yes = answer.get().interestYes();
		Set<String> meaning = new LinkedHashSet<>();
		IntStream.range(0, Math.min(yes.size(), asked.size())).boxed()
				.filter(i -> !yes.get(i).isNaN() && yes.get(i) >= MIN_MEANING_YES)
				.sorted(Comparator.comparing((Integer i) -> yes.get(i)).reversed())
				.limit(MAX_MATCHES)
				.forEach(i -> meaning.add(asked.get(i).key()));
		return new Understood(s, Set.copyOf(meaning));
	}

	/** Jev is configured and this server's admin allowed AI. */
	public boolean decisionsAvailable(long guildId) {
		return model.getIfAvailable() != null && props.decisionsEnabled() && health.jevUsable()             // DEV-17
				&& guilds.activePolicy(guildId).map(GuildPolicy::allowModel).orElse(false);
	}

	/** Jev may judge close calls on this server. */
	public boolean closeCallsAvailable(long guildId) {
		return props.features().closeCalls() && decisionsAvailable(guildId);
	}

	/** How close to the DM line a member's score must be for a close call. */
	public double closeCallBand() {
		return props.closeCallBand();
	}

	/**
	 * Close calls (P69): for each label (why some member would hear about the message), how likely Jev thinks it needs
	 * their attention right now rather than in their digest. One call for at most {@value #MAX_CLOSE_CALLS} labels.
	 *
	 * @return label → probability of "now"; missing labels had no valid answer (or Jev wasn't asked)
	 */
	public Map<String, Double> closeCalls(long guildId, String text, List<String> labels) {
		DecisionModel m = model.getIfAvailable();
		List<String> asked = labels.stream().distinct().limit(MAX_CLOSE_CALLS).toList();
		if (m == null || asked.isEmpty() || text == null || text.isBlank() || !closeCallsAvailable(guildId)) {
			return Map.of();
		}
		List<String> sent = asked.stream().map(l -> Redactor.clip(l, 80)).toList();
		Optional<List<Double>> yes = gate.call(guildId, "close_call", m.name(), ModelGate.Quota.CLOSE_CALLS,
				() -> m.closeCalls(Redactor.redact(text), sent, props.timeout()));
		Map<String, Double> out = new LinkedHashMap<>();
		yes.ifPresent(y -> {
			for (int i = 0; i < Math.min(y.size(), asked.size()); i++) {
				if (!y.get(i).isNaN()) {
					out.put(asked.get(i), y.get(i));
				}
			}
		});
		return out;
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
		DecisionModel m = model.getIfAvailable();
		return gate.state(m == null ? "none" : m.name());
	}

	/** The breakers, budgets and daily counts live in memory; tests reset them. */
	void reset() {
		gate.reset();
	}
}
