package app.attention.rules;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import app.attention.discordadapter.UserError;
import app.attention.profile.CustomRule;
import app.attention.profile.EventTypes;
import app.attention.profile.TopicCatalog;
import app.attention.understanding.AiAssist;
import org.springframework.stereotype.Service;

/**
 * Turns a plain-language alert description into an editable draft {@link CustomRule}. With AI allowed on the server
 * (P68), Claude drafts it (synonyms and variants the member would expect); only topics, kinds of message and channels the
 * member can actually choose are kept. Otherwise, or if the AI draft isn't usable, the rule-based proposer drafts it. The
 * member always reviews the draft before anything is saved.
 */
@Service
public class RuleDraftService {

	/** @param byAi drafted by the AI (shown to the member so they know to check it) */
	public record Draft(CustomRule rule, boolean byAi) {
	}

	private static final Pattern CHANNEL_MENTION = Pattern.compile("<#(\\d+)>");

	private final RuleProposer proposer;
	private final TopicCatalog topics;
	private final AiAssist ai;

	RuleDraftService(TopicCatalog topics, AiAssist ai) {
		this.proposer = new RuleProposer(topics);
		this.topics = topics;
		this.ai = ai;
	}

	/** Drafting may call the AI (up to its draft timeout); Discord callers defer their reply first. */
	public boolean aiAvailable(long guildId) {
		return ai.available(guildId, AiAssist.Feature.RULE_DRAFTS);
	}

	/**
	 * Drafts a rule from plain-language text. Callers pass only channels the member can see.
	 */
	public CustomRule proposeFromDescription(long guildId, String description, Map<String, Long> visibleChannelsByName) {
		return draft(guildId, description, visibleChannelsByName).rule();
	}

	/** Like {@link #proposeFromDescription}, and says whether the AI drafted it. */
	public Draft draft(long guildId, String description, Map<String, Long> visibleChannelsByName) {
		if (description == null || description.isBlank() || description.strip().length() < 5) {
			throw new UserError("Describe what you want to be alerted about (at least 5 characters).");
		}
		CustomRule byRules = proposer.fromDescription(guildId, description, visibleChannelsByName);
		Optional<CustomRule> byAi = fromAi(guildId, description, visibleChannelsByName, byRules.channels());
		if (byAi.isPresent()) {
			return new Draft(byAi.get(), true);
		}
		try {
			byRules.validate();
		}
		catch (UserError e) {
			throw new UserError("I couldn't find anything to match in that. Put the exact words in quotes, e.g. "
					+ "alert me when someone says \"build failed\" in #qa, or build the rule manually.");
		}
		return new Draft(byRules, false);
	}

	private Optional<CustomRule> fromAi(long guildId, String description, Map<String, Long> visible, Set<Long> mentionedChannels) {
		if (!aiAvailable(guildId)) {
			return Optional.empty();
		}
		Map<String, String> topicChoices = new LinkedHashMap<>();
		List<String> ids = new java.util.ArrayList<>(topics.serverTopics(guildId).keySet());
		ids.addAll(topics.defaultIds());
		for (String id : ids) {
			topicChoices.putIfAbsent(id, String.join(", ", topics.terms(guildId, id).stream().limit(5).toList()));
		}
		// Channel mentions become names the AI can refer back to (ids are never sent).
		Map<Long, String> names = new HashMap<>();
		visible.forEach((name, id) -> names.put(id, name));
		String words = CHANNEL_MENTION.matcher(description)
				.replaceAll(m -> java.util.regex.Matcher.quoteReplacement("#" + names.getOrDefault(Long.parseLong(m.group(1)), "channel")));
		return ai.draftRule(guildId, words, topicChoices, visible.keySet())
				.flatMap(idea -> toRule(idea, topicChoices.keySet(), visible, mentionedChannels));
	}

	/** Keeps only what the member could have chosen themselves; a rule that ends up empty isn't used. */
	static Optional<CustomRule> toRule(AiAssist.RuleIdea idea, Set<String> topicIds, Map<String, Long> visible, Set<Long> mentionedChannels) {
		List<String> phrases = idea.phrases().stream().map(p -> p.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip())
				.filter(p -> p.length() >= 2 && p.length() <= 64).distinct().limit(CustomRule.MAX_PHRASES).toList();
		Set<String> found = new LinkedHashSet<>(idea.topics().stream().filter(topicIds::contains).toList());
		Set<String> types = new LinkedHashSet<>(idea.eventTypes().stream().filter(EventTypes.LABELS::containsKey).toList());
		Set<Long> channels = new LinkedHashSet<>(mentionedChannels);
		for (String name : idea.channels()) {
			Long id = visible.get(name.replaceFirst("^#", "").toLowerCase(Locale.ROOT));
			if (id != null) {
				channels.add(id);
			}
		}
		String name = idea.name().isBlank() ? RuleProposer.name(phrases, found, types)
				: idea.name().length() <= CustomRule.MAX_NAME ? idea.name() : idea.name().substring(0, CustomRule.MAX_NAME - 1) + "…";
		CustomRule rule = new CustomRule(null, name, phrases, idea.allPhrases() && phrases.size() > 1, found, types, channels,
				CustomRule.Action.valueOf(idea.action()));
		try {
			rule.validate();
			return Optional.of(rule);
		}
		catch (UserError e) {
			return Optional.empty();
		}
	}
}
