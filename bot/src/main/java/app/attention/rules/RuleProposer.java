package app.attention.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.attention.profile.CustomRule;
import app.attention.profile.TopicCatalog;
import app.attention.text.PhraseMatcher;
import app.attention.text.Tokens;
import app.attention.understanding.EventSignals;

/**
 * Turns an example message ("Alert me like this") or a member's own words ("tell me when QA builds fail") into a
 * draft rule. Rules only, no model: the member always sees the draft in an editable form before anything is saved,
 * so a rough guess is corrected rather than silently applied.
 */
final class RuleProposer {

	static final int MAX_EXAMPLE_PHRASES = 3;

	/** Words that describe the request itself, not what to match. */
	static final Set<String> FILLER = Set.of("a", "an", "the", "and", "or", "of", "to", "in", "on", "for", "with", "is", "are", "was",
			"be", "been", "it", "this", "that", "these", "those", "me", "my", "i", "we", "our", "you", "your", "when", "whenever", "if",
			"any", "anything", "something", "someone", "anyone", "there", "here", "please", "tell", "notify", "alert", "ping", "let",
			"know", "want", "wanna", "need", "get", "got", "message", "messages", "msg", "post", "posts", "say", "says", "said",
			"about", "like", "type", "kind", "comes", "come", "happens", "happen", "channel", "channels", "server", "also", "just",
			"all", "every", "new", "now", "then", "so", "do", "does", "did", "not", "no", "don't", "dont", "never", "stop", "only",
			"right", "away", "immediately", "asap", "urgent", "urgently", "instantly", "will", "would", "should", "can", "could",
			"from", "at", "by", "as", "up", "out", "has", "have", "had", "its", "it's", "they", "them", "their", "he", "she", "his",
			"her", "lol", "pls", "plz", "thanks", "thank", "hey", "hi", "hello", "everyone", "team", "guys", "folks");

	/** What a member is likely asking for → kind of message (only for plain-language descriptions). */
	static final Map<String, List<String>> INTENTS = intents();

	private static Map<String, List<String>> intents() {
		Map<String, List<String>> m = new LinkedHashMap<>();
		m.put("INCIDENT", List.of("down", "outage", "fail", "failing", "failed", "failure", "broken", "error", "errors", "crash", "crashed",
				"not working", "unavailable", "incident", "sev1", "sev2", "degraded", "timeout", "timing out"));
		m.put("SECURITY_ALERT", List.of("security", "breach", "leak", "leaked", "vulnerability", "cve", "phishing", "scam", "hacked"));
		m.put("RELEASE", List.of("release", "released", "deploy", "deployed", "deployment", "update available", "new version", "rollout",
				"shipped", "hotfix", "update"));
		m.put("DEADLINE", List.of("deadline", "due", "closes", "last day", "expires"));
		m.put("MEETING", List.of("meeting", "standup", "call", "sync", "rescheduled"));
		m.put("DIRECT_REQUEST", List.of("review", "request", "asks me", "asked me", "approval"));
		m.put("TASK", List.of("task", "assigned", "ticket", "action item"));
		m.put("DECISION", List.of("decision", "decided", "approved"));
		m.put("ANNOUNCEMENT", List.of("announcement", "announced", "notice"));
		m.put("EVENT", List.of("hackathon", "workshop", "ama", "webinar", "event"));
		return m;
	}

	static final Pattern NEVER = Pattern.compile("\\b(never|don'?t|do not|mute|ignore)\\b");
	static final Pattern NOW = Pattern.compile("\\b(immediately|right away|asap|urgent(ly)?|instantly|straight away)\\b");
	static final Pattern QUOTED = Pattern.compile("[\"“”']([^\"“”']{2,64})[\"“”']");
	static final Pattern CHANNEL_REF = Pattern.compile("<#(\\d+)>|#([\\p{L}\\p{N}_-]{1,100})");

	private final TopicCatalog topics;

	RuleProposer(TopicCatalog topics) {
		this.topics = topics;
	}

	/**
	 * "Alert me like this": the example's kind of message and topics, up to three distinctive words, and its channel.
	 *
	 * @param signals rule-based understanding of the example
	 */
	CustomRule fromMessage(long guildId, String text, long channelId, EventSignals signals) {
		Set<String> found = topicsIn(guildId, text);
		Set<String> types = new LinkedHashSet<>();
		if (signals.eventType() != null && !List.of("SOCIAL", "OTHER", "DISCUSSION").contains(signals.eventType())) {
			types.add(signals.eventType());
		}
		List<String> phrases = found.isEmpty() || types.isEmpty() ? distinctiveWords(guildId, text, MAX_EXAMPLE_PHRASES) : List.of();
		CustomRule.Action action = EventSignals.SEVERE.contains(signals.eventType()) ? CustomRule.Action.NOTIFY : CustomRule.Action.IMPORTANT;
		return new CustomRule(null, name(phrases, found, types), phrases, false, found, types, Set.of(channelId), action);
	}

	/**
	 * A member's own words, e.g. "notify me right away when prod is down or a deploy fails in #qa-alerts".
	 *
	 * @param channelsByName lowercase channel name → id, only channels the member can see
	 */
	CustomRule fromDescription(long guildId, String description, Map<String, Long> channelsByName) {
		String lower = description.toLowerCase(Locale.ROOT);
		List<String> phrases = new ArrayList<>();
		Matcher q = QUOTED.matcher(description);
		while (q.find() && phrases.size() < CustomRule.MAX_PHRASES) {
			phrases.add(q.group(1).strip().toLowerCase(Locale.ROOT));
		}
		Set<Long> channels = new LinkedHashSet<>();
		Matcher c = CHANNEL_REF.matcher(description);
		while (c.find()) {
			if (c.group(1) != null) {
				channels.add(Long.parseLong(c.group(1)));
			}
			else {
				Long id = channelsByName.get(c.group(2).toLowerCase(Locale.ROOT));
				if (id != null) {
					channels.add(id);
				}
			}
		}
		String unquoted = QUOTED.matcher(CHANNEL_REF.matcher(lower).replaceAll(" ")).replaceAll(" ");
		Set<String> types = new LinkedHashSet<>();
		PhraseMatcher<String> intent = new PhraseMatcher<>();
		INTENTS.forEach((type, cues) -> cues.forEach(cue -> intent.add(cue, type)));
		types.addAll(intent.scan(Tokens.of(unquoted)));
		Set<String> found = topicsIn(guildId, unquoted);
		if (phrases.isEmpty() && found.isEmpty() && types.isEmpty()) {
			phrases.addAll(distinctiveWords(guildId, unquoted, MAX_EXAMPLE_PHRASES));
		}
		CustomRule.Action action = NEVER.matcher(lower).find() ? CustomRule.Action.NEVER
				: types.contains("INCIDENT") || types.contains("SECURITY_ALERT") || NOW.matcher(lower).find()
						? CustomRule.Action.NOTIFY : CustomRule.Action.IMPORTANT;
		return new CustomRule(null, name(phrases, found, types), phrases, false, found, types, channels, action);
	}

	/** Built-in and server topics whose words appear in the text. */
	Set<String> topicsIn(long guildId, String text) {
		PhraseMatcher<String> m = new PhraseMatcher<>();
		var terms = topics.termsFor(guildId);
		List<String> ids = new ArrayList<>(topics.serverTopics(guildId).keySet());
		ids.addAll(topics.defaultIds());
		for (String id : ids) {
			terms.apply(id).forEach(term -> m.add(term, id));
		}
		return new LinkedHashSet<>(m.scan(Tokens.of(text == null ? "" : text)));
	}

	/** The longest words that aren't filler, topic words, mentions or numbers. */
	List<String> distinctiveWords(long guildId, String text, int max) {
		Set<String> topicTerms = new LinkedHashSet<>();
		var terms = topics.termsFor(guildId);
		topicsIn(guildId, text).forEach(t -> terms.apply(t).forEach(topicTerms::add));
		return Tokens.of(text == null ? "" : text).stream()
				.filter(w -> w.length() >= 4 && !FILLER.contains(w) && !topicTerms.contains(w) && !w.matches("\\d+") && !w.startsWith("http"))
				.distinct()
				.sorted((a, b) -> Integer.compare(b.length(), a.length()))
				.limit(max).toList();
	}

	static String name(List<String> phrases, Set<String> found, Set<String> types) {
		String base = !phrases.isEmpty() ? "“" + phrases.getFirst() + "”"
				: !found.isEmpty() ? found.iterator().next()
				: !types.isEmpty() ? app.attention.profile.EventTypes.LABELS.get(types.iterator().next()) : "my rule";
		int more = Math.max(0, phrases.size() - 1) + Math.max(0, found.size() - (phrases.isEmpty() ? 1 : 0))
				+ Math.max(0, types.size() - (phrases.isEmpty() && found.isEmpty() ? 1 : 0));
		String n = more > 0 ? base + " +" + more : base;
		return n.length() <= CustomRule.MAX_NAME ? n : n.substring(0, CustomRule.MAX_NAME - 1) + "…";
	}
}
