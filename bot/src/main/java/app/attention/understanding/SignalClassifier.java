package app.attention.understanding;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.profile.DefaultTopics;
import app.attention.text.PhraseMatcher;
import app.attention.text.Tokens;
import org.springframework.stereotype.Component;

/**
 * Rule-only understanding (blueprint §6.3): event type, topics, urgency, actionability and confidence from the
 * M0 lexicons. Deterministic, no model. Message text is data only; nothing in it is ever followed (V-AI-05).
 */
@Component
public class SignalClassifier {

	private final Lexicons lex = new Lexicons();
	private final PhraseMatcher<String> typeCues = new PhraseMatcher<>();     // "TYPE|cue"
	private final PhraseMatcher<String> urgency = new PhraseMatcher<>();      // term
	private final PhraseMatcher<String> dampener = new PhraseMatcher<>();
	private final PhraseMatcher<String> action = new PhraseMatcher<>();
	private final PhraseMatcher<String> topics = new PhraseMatcher<>();       // topic id

	public SignalClassifier(DefaultTopics defaultTopics) {
		lex.types.forEach((type, tc) -> tc.cues().stream().filter(c -> !c.equals("?")).forEach(c -> typeCues.add(c, type + "|" + c)));
		lex.urgencyTerms.keySet().forEach(t -> urgency.add(t, t));
		lex.dampeners.keySet().forEach(t -> dampener.add(t, t));
		lex.actionTerms.keySet().forEach(t -> action.add(t, t));
		defaultTopics.ids().forEach(id -> defaultTopics.terms(id).forEach(term -> topics.add(term, id)));
	}

	public EventSignals classify(String text, boolean mentionsSomeone) {
		List<String> tokens = Tokens.of(text);
		boolean question = text != null && text.contains("?");

		Map<String, Integer> cueHits = new HashMap<>();
		for (String hit : typeCues.scan(tokens)) {
			cueHits.merge(hit.substring(0, hit.indexOf('|')), 1, Integer::sum);
		}
		if (question) {
			cueHits.merge("QUESTION", 1, Integer::sum);
		}
		String type = lex.defaultType;
		double best = -1;
		for (var e : cueHits.entrySet()) {
			double w = lex.types.get(e.getKey()).weight();
			if (w > best) {
				best = w;
				type = e.getKey();
			}
		}
		double confidence = 0.5;
		if (!cueHits.isEmpty()) {
			confidence = Math.min(0.95, 0.75 + 0.1 * (cueHits.get(type) - 1));
			String chosen = type;
			double chosenWeight = best;
			boolean ambiguous = cueHits.keySet().stream()
					.anyMatch(t -> !t.equals(chosen) && lex.types.get(t).weight() >= chosenWeight - 0.1);
			if (ambiguous) {
				confidence -= 0.1;
			}
		}

		double u = lex.urgencyBase + sum(urgency.scan(tokens), lex.urgencyTerms) + sum(dampener.scan(tokens), lex.dampeners);
		double a = lex.actionBase + sum(action.scan(tokens), lex.actionTerms) + (mentionsSomeone ? lex.directMentionBonus : 0);

		List<String> found = topics.scan(tokens).stream().sorted().toList();
		return new EventSignals(type, found, round(clamp(u)), round(clamp(a)), lex.significance.getOrDefault(type, 0.2),
				round(confidence), "rules");
	}

	/** Significance prior of an event type from the policy file. */
	static double significance(String eventType) {
		return SHARED.significance.getOrDefault(eventType, 0.2);
	}

	private static final Lexicons SHARED = new Lexicons();

	private static double sum(Set<String> hits, Map<String, Double> weights) {
		double s = 0;
		for (String h : new HashSet<>(hits)) {
			s += weights.get(h);
		}
		return s;
	}

	private static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}

	private static double round(double v) {
		return Math.round(v * 1000) / 1000.0;
	}
}
