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
	private final PhraseMatcher<String> actionDampener = new PhraseMatcher<>();
	private final PhraseMatcher<String> topics = new PhraseMatcher<>();       // topic id
	private final PhraseMatcher<String> negatives = new PhraseMatcher<>();    // type cancelled by the phrase
	/** Cues with no letters or digits (?, emoji): matched against the raw text, since tokenization drops symbols. */
	private final java.util.List<String[]> symbolCues = new java.util.ArrayList<>();   // {type, symbol}
	private final Map<String, Double> symbolUrgency = new java.util.HashMap<>();

	public SignalClassifier(DefaultTopics defaultTopics) {
		lex.types.forEach((type, tc) -> {
			for (String c : tc.cues()) {
				if (Tokens.of(c).isEmpty()) {
					symbolCues.add(new String[] { type, c });
				}
				else {
					typeCues.add(c, type + "|" + c);
				}
			}
			tc.negativeCues().forEach(n -> negatives.add(n, type));
		});
		lex.dampeners.forEach((t, w) -> {
			if (Tokens.of(t).isEmpty()) {
				symbolUrgency.put(t, w);
			}
		});
		lex.urgencyTerms.keySet().forEach(t -> urgency.add(t, t));
		lex.dampeners.keySet().forEach(t -> dampener.add(t, t));
		lex.actionTerms.keySet().forEach(t -> action.add(t, t));
		lex.actionDampeners.keySet().forEach(t -> actionDampener.add(t, t));
		defaultTopics.ids().forEach(id -> defaultTopics.terms(id).forEach(term -> topics.add(term, id)));
	}

	public EventSignals classify(String text, boolean mentionsSomeone) {
		List<String> tokens = Tokens.of(text);
		boolean question = text != null && text.contains("?");

		Map<String, Integer> cueHits = new HashMap<>();
		for (String hit : typeCues.scan(tokens)) {
			cueHits.merge(hit.substring(0, hit.indexOf('|')), 1, Integer::sum);
		}
		for (String[] sc : symbolCues) {
			if (text != null && text.contains(sc[1])) {
				cueHits.merge(sc[0], 1, Integer::sum);
			}
		}
		for (String cancelled : negatives.scan(tokens)) {
			cueHits.remove(cancelled);                                        // e.g. "incident review call" is not an incident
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
		// A request that @mentions someone is a request, even when it talks about a failure (not a new incident).
		if (mentionsSomeone && cueHits.containsKey("DIRECT_REQUEST") && !"SECURITY_ALERT".equals(type)) {
			type = "DIRECT_REQUEST";
			best = lex.types.get(type).weight();
		}
		// A plain question about an event, meeting, release or announcement is a question.
		if (isPlainQuestion(text, tokens) && List.of("EVENT", "MEETING", "RELEASE", "ANNOUNCEMENT", "DISCUSSION", "OTHER").contains(type)) {
			type = "QUESTION";
			best = lex.types.get(type).weight();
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

		// Start from the event type's prior, then adjust by cue terms (V1 design: type sets the baseline, words move it).
		Lexicons.TypeCues tc = lex.types.get(type);
		double uPrior = tc == null ? lex.defaultUrgencyPrior : tc.urgencyPrior();
		double aPrior = tc == null ? lex.defaultActionPrior : tc.actionPrior();
		double u = uPrior + sum(urgency.scan(tokens), lex.urgencyTerms) + sum(dampener.scan(tokens), lex.dampeners);
		u += timeProximity(text);
		for (var e : symbolUrgency.entrySet()) {
			if (text != null && text.contains(e.getKey())) {
				u += e.getValue();
			}
		}
		double a = aPrior + sum(action.scan(tokens), lex.actionTerms) + sum(actionDampener.scan(tokens), lex.actionDampeners)
				+ (mentionsSomeone ? lex.directMentionBonus : 0);

		List<String> found = topics.scan(tokens).stream().sorted().toList();
		return new EventSignals(type, found, round(clamp(u)), round(clamp(a)), lex.significance.getOrDefault(type, 0.2),
				round(confidence), "rules");
	}

	private static final java.util.regex.Pattern IN_MINUTES = java.util.regex.Pattern.compile("(?i)\\bin\\s+(\\d{1,3})\\s*(?:m|min|mins|minute|minutes)\\b");
	private static final java.util.regex.Pattern IN_HOURS = java.util.regex.Pattern.compile("(?i)\\bin\\s+(\\d{1,2})\\s*(?:h|hr|hrs|hour|hours)\\b");

	/** "closes in 45 minutes" is imminent (+0.5 within an hour); "in 2 hours" is soon (+0.35 within 3 hours). */
	static double timeProximity(String text) {
		if (text == null) {
			return 0;
		}
		var m = IN_MINUTES.matcher(text);
		if (m.find() && Integer.parseInt(m.group(1)) <= 60) {
			return 0.5;
		}
		var h = IN_HOURS.matcher(text);
		if (h.find() && Integer.parseInt(h.group(1)) <= 3) {
			return 0.35;
		}
		return 0;
	}

	static final java.util.Set<String> INTERROGATIVES = java.util.Set.of("when", "where", "what", "why", "how", "who", "which", "is", "are",
			"doe", "do", "anyone", "can", "could", "should", "will");

	/** Ends with "?" and starts like a question ("When is…", "Does anyone…"). */
	static boolean isPlainQuestion(String text, List<String> tokens) {
		return text != null && text.strip().endsWith("?") && !tokens.isEmpty() && INTERROGATIVES.contains(tokens.get(0));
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
