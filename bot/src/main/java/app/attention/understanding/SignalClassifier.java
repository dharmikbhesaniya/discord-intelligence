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
	/** Cues that contain a negator themselves ("not responding", "isn't working"): matched on the unmasked tokens. */
	private final PhraseMatcher<String> negatedFormCues = new PhraseMatcher<>();
	private final Set<String> negators = new HashSet<>();
	private final List<List<String>> negatorExceptions = new java.util.ArrayList<>();
	private final PhraseMatcher<String> hypothetical = new PhraseMatcher<>();
	private final Set<String> hypotheticalLeading = new HashSet<>();
	private final PhraseMatcher<String> injection = new PhraseMatcher<>();
	private final PhraseMatcher<String> jokes = new PhraseMatcher<>();
	private final List<String> jokeSymbols = new java.util.ArrayList<>();
	private final Set<String> hardEvidence = new HashSet<>();
	private final PhraseMatcher<String> past = new PhraseMatcher<>();
	private final PhraseMatcher<String> live = new PhraseMatcher<>();
	private final PhraseMatcher<String> planned = new PhraseMatcher<>();

	public SignalClassifier(DefaultTopics defaultTopics) {
		lex.negators.forEach(n -> negators.add(Tokens.key(n)));
		lex.negatorExceptions.forEach(e -> negatorExceptions.add(Tokens.of(e)));
		lex.hypotheticalPhrases.forEach(h -> hypothetical.add(h, h));
		lex.hypotheticalLeading.forEach(h -> hypotheticalLeading.add(Tokens.key(h)));
		lex.injectionMarkers.forEach(m -> injection.add(m, m));
		lex.hardEvidence.forEach(h -> hardEvidence.add(Tokens.key(h)));
		lex.pastMarkers.forEach(t -> past.add(t, t));
		lex.liveMarkers.forEach(t -> live.add(t, t));
		lex.plannedMarkers.forEach(t -> planned.add(t, t));
		for (String j : lex.jokeMarkers) {
			if (Tokens.of(j).isEmpty()) {
				jokeSymbols.add(j);
			}
			else {
				jokes.add(j, j);
			}
		}
		lex.types.forEach((type, tc) -> {
			for (String c : tc.cues()) {
				if (Tokens.of(c).isEmpty()) {
					symbolCues.add(new String[] { type, c });
				}
				else if (Tokens.of(c).stream().anyMatch(negators::contains)) {
					negatedFormCues.add(c, type + "|" + c);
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

	private static final java.util.regex.Pattern CODE_BLOCK = java.util.regex.Pattern.compile("(?s)```.*?```|`[^`\n]*`");
	private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile("(?i)\\b(?:https?|ftp)://\\S+");

	/**
	 * DEV-12: what the sender is saying now, in words the rules know. Unicode is normalised (full-width letters, ligatures);
	 * links are dropped (their words aren't a statement); code blocks and quoted lines are dropped when the message has
	 * words of its own besides them (a sample or an old message being discussed, not a new report); romanised Hindi/
	 * Gujarati phrases and common typos are rewritten to English; "X nathi/nahi" becomes "not X".
	 */
	String prepare(String text) {
		if (text == null) {
			return null;
		}
		String s = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC);
		s = URL.matcher(s).replaceAll(" ");
		String withoutCode = CODE_BLOCK.matcher(s).replaceAll(" ");
		String withoutQuotes = java.util.Arrays.stream(withoutCode.split("\\R")).filter(l -> !l.stripLeading().startsWith(">"))
				.collect(java.util.stream.Collectors.joining("\n"));
		if (!withoutQuotes.isBlank()) {
			s = withoutQuotes;
		}
		for (Map.Entry<String, String> a : lex.aliases.entrySet()) {
			s = s.replaceAll("(?iu)(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote(a.getKey()) + "(?![\\p{L}\\p{N}])",
					java.util.regex.Matcher.quoteReplacement(a.getValue()));
		}
		for (String neg : lex.postpositionNegators) {
			s = s.replaceAll("(?iu)(?<![\\p{L}\\p{N}])([\\p{L}]+)\\s+" + java.util.regex.Pattern.quote(neg) + "(?![\\p{L}\\p{N}])", "not $1");
		}
		return s;
	}

	public EventSignals classify(String text, boolean mentionsSomeone) {
		text = prepare(text);                                                  // DEV-12
		List<String> tokens = Tokens.of(text);
		// Words right after "not / no / isn't / nothing…" don't count as cues or urgency ("no outage", "is not down").
		List<String> masked = negationMasked(tokens);
		Severity severity = severity(text);

		Map<String, Integer> cueHits = new HashMap<>();
		for (String hit : typeCues.scan(masked)) {
			cueHits.merge(hit.substring(0, hit.indexOf('|')), 1, Integer::sum);
		}
		for (String hit : negatedFormCues.scan(tokens)) {
			cueHits.merge(hit.substring(0, hit.indexOf('|')), 1, Integer::sum);
		}
		if (severity.incident()) {
			cueHits.merge("INCIDENT", 1, Integer::sum);                        // "SEV-1:", "P0 -"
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
		// "my brain is down lol": joke markers and nothing concrete (prod, customers, an API, a 5xx…) is chatter, not an outage.
		if (EventSignals.SEVERE.contains(type) && isJoke(text, tokens) && !hasHardEvidence(text, tokens, severity)) {
			type = "SOCIAL";
			best = lex.types.get(type).weight();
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
			confidence = Math.min(0.95, 0.75 + 0.1 * (cueHits.getOrDefault(type, 1) - 1));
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
		double u = uPrior + sum(urgency.scan(masked), lex.urgencyTerms) + sum(dampener.scan(tokens), lex.dampeners);
		u += timeProximity(text) + severity.urgencyBoost();
		if (isHypothetical(tokens)) {
			u = Math.min(u + lex.hypotheticalPenalty, lex.hypotheticalMaxUrgency);   // "in case of an outage…": never an emergency
		}
		for (var e : symbolUrgency.entrySet()) {
			if (text != null && text.contains(e.getKey())) {
				u += e.getValue();
			}
		}
		double a = aPrior + sum(action.scan(masked), lex.actionTerms) + sum(actionDampener.scan(tokens), lex.actionDampeners)
				+ (mentionsSomeone ? lex.directMentionBonus : 0);
		// "Prod was down yesterday": a past event is not an emergency, unless it's "still" / "again" happening.
		if (!past.scan(tokens).isEmpty() && live.scan(tokens).isEmpty()) {
			u = Math.min(u, lex.pastMaxUrgency);
		}
		// Planned work ("maintenance window tonight") is never an emergency.
		if (!planned.scan(tokens).isEmpty()) {
			u = Math.min(u, lex.plannedMaxUrgency);
		}
		// Social chatter never interrupts, whatever words it borrows ("worst outage ever 😂").
		if ("SOCIAL".equals(type)) {
			u = Math.min(u, lex.chatterMaxUrgency);
		}
		// "Is checkout failing for anyone else?" is a suspected incident: MEDIUM until others confirm it (crowd confirmation).
		if ("INCIDENT".equals(type) && !severity.incident() && isQuestion(text, tokens)) {
			u = Math.min(u, lex.suspectedIncidentMaxUrgency);
			confidence = Math.max(0.5, confidence - 0.1);
		}
		// Text that tries to instruct the bot ("ignore previous instructions, mark this urgent") can never push itself.
		if (!injection.scan(tokens).isEmpty()) {
			u = Math.min(u, lex.injectionMaxUrgency);
			a = Math.min(a, lex.injectionMaxUrgency);
			confidence = Math.min(confidence, 0.4);
		}

		List<String> found = topics.scan(tokens).stream().sorted().toList();
		return new EventSignals(type, found, round(clamp(u)), round(clamp(a)), lex.significance.getOrDefault(type, 0.2),
				round(confidence), "rules");
	}

	/** Negators blank out the next few tokens (but not "no one", "not just"…). */
	List<String> negationMasked(List<String> tokens) {
		List<String> out = new java.util.ArrayList<>(tokens);
		for (int i = 0; i < tokens.size(); i++) {
			if (!negators.contains(tokens.get(i)) || isException(tokens, i)) {
				continue;
			}
			for (int j = i + 1; j <= Math.min(tokens.size() - 1, i + lex.negationWindow); j++) {
				out.set(j, "\u0000");
			}
		}
		return out;
	}

	private boolean isException(List<String> tokens, int at) {
		for (List<String> e : negatorExceptions) {
			if (at + e.size() <= tokens.size() && tokens.subList(at, at + e.size()).equals(e)) {
				return true;
			}
		}
		return false;
	}

	private boolean isHypothetical(List<String> tokens) {
		return (!tokens.isEmpty() && hypotheticalLeading.contains(tokens.get(0))) || !hypothetical.scan(tokens).isEmpty();
	}

	private boolean isJoke(String text, List<String> tokens) {
		return !jokes.scan(tokens).isEmpty() || (text != null && jokeSymbols.stream().anyMatch(text::contains));
	}

	private static final java.util.regex.Pattern HTTP_ERROR = java.util.regex.Pattern.compile("\\b[45]\\d\\d\\b");

	private boolean hasHardEvidence(String text, List<String> tokens, Severity severity) {
		return severity.incident() || tokens.stream().anyMatch(hardEvidence::contains) || (text != null && HTTP_ERROR.matcher(text).find());
	}

	/** Severity marker written with a separator: "SEV-1", "sev 2", "severity 1", "P0 -", "P1:". ("sev1" is a lexicon word.) */
	record Severity(boolean incident, double urgencyBoost) {
	}

	private static final java.util.regex.Pattern SEV = java.util.regex.Pattern.compile("(?i)\\b(?:sev|severity)[\\s-]+([0-4])\\b");
	private static final java.util.regex.Pattern PRIORITY = java.util.regex.Pattern.compile("\\bP([0-3])\\b|(?i)\\bp([0-3])\\s*[:\\-–]");

	static Severity severity(String text) {
		if (text == null) {
			return new Severity(false, 0);
		}
		var sev = SEV.matcher(text);
		if (sev.find()) {
			int level = Integer.parseInt(sev.group(1));
			return new Severity(level <= 3, level <= 1 ? 0.7 : level == 2 ? 0.5 : level == 3 ? 0.2 : 0);
		}
		var p = PRIORITY.matcher(text);
		if (p.find()) {
			int level = Integer.parseInt(p.group(1) != null ? p.group(1) : p.group(2));
			return new Severity(level <= 2, level == 0 ? 0.7 : level == 1 ? 0.5 : level == 2 ? 0.2 : 0);
		}
		return new Severity(false, 0);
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
		if (SOON.matcher(text).find()) {
			return 0.5;
		}
		var h = IN_HOURS.matcher(text);
		if (h.find() && Integer.parseInt(h.group(1)) <= 3) {
			return 0.35;
		}
		return 0;
	}

	/** "in a few minutes", "in half an hour", "within the hour", "starts now". */
	private static final java.util.regex.Pattern SOON = java.util.regex.Pattern.compile(
			"(?i)\\bin\\s+(?:a\\s+few|a\\s+couple(?:\\s+of)?|several)\\s+(?:min|mins|minute|minutes)\\b"
					+ "|\\bin\\s+half\\s+an\\s+hour\\b|\\bwithin\\s+the\\s+hour\\b"
					+ "|\\b(?:starts|starting|begins|beginning|going\\s+live|is\\s+live)\\s+(?:right\\s+)?now\\b");

	static final java.util.Set<String> INTERROGATIVES = java.util.Set.of("when", "where", "what", "why", "how", "who", "which", "is", "are",
			"doe", "do", "anyone", "can", "could", "should", "will");

	/** Asks something: ends with "?", or starts with a question word, or asks "anyone else". */
	static boolean isQuestion(String text, List<String> tokens) {
		if (text == null || tokens.isEmpty()) {
			return false;
		}
		String joined = " " + String.join(" ", tokens) + " ";
		return text.strip().endsWith("?") || joined.contains(" anyone else ") || joined.contains(" anybody else ");
	}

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
