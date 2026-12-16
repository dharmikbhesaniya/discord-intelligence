package app.attention.candidates;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import app.attention.profile.Profile;
import app.attention.text.PhraseMatcher;

/**
 * A server's compiled rules (blueprint §6.5): one phrase matcher for every opted-in member's topics and
 * keywords, plus channel lookups. Built once, reused for every message until a profile or enrollment changes.
 */
final class RuleIndex {

	enum Kind { TOPIC, KEYWORD, ALWAYS, MUTED, RULE_PHRASE, RULE_TOPIC, CUSTOM_KIND }

	/** @param rule index into {@link #rules} for RULE_* kinds, else -1 */
	record Target(long userId, Kind kind, String label, int rule) {

		Target(long userId, Kind kind, String label) {
			this(userId, kind, label, -1);
		}
	}

	/** A member's custom rule (P62) as compiled for matching. */
	record CompiledRule(long userId, app.attention.profile.CustomRule rule) {
	}

	final Set<Long> members;
	final PhraseMatcher<Target> phrases = new PhraseMatcher<>();
	final Map<Long, Set<Long>> highChannels = new HashMap<>();
	final Map<Long, Set<Long>> ignoredChannels = new HashMap<>();
	final Map<String, Set<Long>> eventTypes = new HashMap<>();
	final java.util.List<CompiledRule> rules = new java.util.ArrayList<>();
	/** Rules with no words or topics (only kind of message / channel): checked on every message. */
	final java.util.List<Integer> structuralRules = new java.util.ArrayList<>();

	private RuleIndex(Set<Long> members) {
		this.members = Set.copyOf(members);
	}

	/**
	 * @param members    opted-in members (members without rules can still be mentioned)
	 * @param profiles   their profiles
	 * @param topicTerms topic id → match terms (from the M0 lexicon)
	 */
	static RuleIndex compile(Set<Long> members, Map<Long, Profile> profiles, Function<String, Iterable<String>> topicTerms) {
		RuleIndex index = new RuleIndex(members);
		profiles.forEach((user, p) -> {
			if (!members.contains(user)) {
				return;
			}
			for (String topic : p.topics()) {
				for (String term : topicTerms.apply(topic)) {
					index.phrases.add(term, new Target(user, Kind.TOPIC, topic));
				}
			}
			for (String topic : p.mutedTopics()) {
				for (String term : topicTerms.apply(topic)) {
					index.phrases.add(term, new Target(user, Kind.MUTED, topic));
				}
			}
			p.keywords().forEach(k -> index.phrases.add(k, new Target(user, Kind.KEYWORD, k)));
			p.alwaysKeywords().forEach(k -> index.phrases.add(k, new Target(user, Kind.ALWAYS, k)));
			p.eventTypes().forEach(t -> index.eventTypes.computeIfAbsent(t, k -> new HashSet<>()).add(user));
			p.channels().forEach((channel, level) -> (level == Profile.ChannelLevel.HIGH ? index.highChannels : index.ignoredChannels)
					.computeIfAbsent(channel, c -> new HashSet<>()).add(user));
			for (var kind : p.customKinds()) {
				if (kind.following()) {
					kind.phrases().forEach(phrase -> index.phrases.add(phrase, new Target(user, Kind.CUSTOM_KIND, kind.name())));
				}
			}
			for (var rule : p.rules()) {
				int i = index.rules.size();
				index.rules.add(new CompiledRule(user, rule));
				rule.phrases().forEach(phrase -> index.phrases.add(phrase, new Target(user, Kind.RULE_PHRASE, phrase, i)));
				for (String topic : rule.topics()) {
					for (String term : topicTerms.apply(topic)) {
						index.phrases.add(term, new Target(user, Kind.RULE_TOPIC, topic, i));
					}
				}
				if (rule.phrases().isEmpty() && rule.topics().isEmpty()) {
					index.structuralRules.add(i);
				}
			}
		});
		return index;
	}
}
