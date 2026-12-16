package app.attention.profile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A member's explicit Attention Profile in one server. Only what the member chose; nothing inferred
 * (policy gate D2).
 *
 * @param topics         watched topics (BOOST)
 * @param mutedTopics    topics to never notify about (NEVER beats everything, V-RULE-05)
 * @param keywords       watched keywords (BOOST)
 * @param alwaysKeywords keywords that always notify (ALWAYS)
 * @param channels       channel id → HIGH or IGNORE
 * @param eventTypes     event types the member cares about (BOOST, X = 0.6)
 * @param rules          the member's own criteria (P62)
 * @param customKinds    the member's own kinds of message (P67)
 */
public record Profile(Set<String> topics, Set<String> mutedTopics, List<String> keywords, List<String> alwaysKeywords,
		Map<Long, ChannelLevel> channels, Set<String> eventTypes, List<CustomRule> rules, List<CustomKind> customKinds) {

	public enum ChannelLevel { HIGH, IGNORE }

	public Profile(Set<String> topics, Set<String> mutedTopics, List<String> keywords, List<String> alwaysKeywords,
			Map<Long, ChannelLevel> channels, Set<String> eventTypes) {
		this(topics, mutedTopics, keywords, alwaysKeywords, channels, eventTypes, List.of(), List.of());
	}

	public Profile(Set<String> topics, Set<String> mutedTopics, List<String> keywords, List<String> alwaysKeywords,
			Map<Long, ChannelLevel> channels, Set<String> eventTypes, List<CustomRule> rules) {
		this(topics, mutedTopics, keywords, alwaysKeywords, channels, eventTypes, rules, List.of());
	}

	public static Profile empty() {
		return new Profile(Set.of(), Set.of(), List.of(), List.of(), Map.of(), Set.of(), List.of(), List.of());
	}
}
