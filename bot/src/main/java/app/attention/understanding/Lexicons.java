package app.attention.understanding;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The M0 lexicons and policy, read from the classpath copies of bot/contracts. */
final class Lexicons {

	record TypeCues(double weight, List<String> cues, double urgencyPrior, double actionPrior, List<String> negativeCues) {
	}

	final Map<String, TypeCues> types = new LinkedHashMap<>();
	final String defaultType;
	final double defaultUrgencyPrior;
	final double defaultActionPrior;
	final Map<String, Double> actionDampeners = new LinkedHashMap<>();
	final double urgencyBase;
	final Map<String, Double> urgencyTerms = new LinkedHashMap<>();
	final Map<String, Double> dampeners = new LinkedHashMap<>();
	final double actionBase;
	final Map<String, Double> actionTerms = new LinkedHashMap<>();
	final double directMentionBonus;
	final Map<String, Double> significance = new LinkedHashMap<>();
	// Context rules (lexicon/context.json).
	final int negationWindow;
	final List<String> negators;
	final List<String> negatorExceptions;
	final double hypotheticalPenalty;
	final double hypotheticalMaxUrgency;
	final List<String> hypotheticalLeading;
	final List<String> hypotheticalPhrases;
	final List<String> injectionMarkers;
	final double injectionMaxUrgency;
	final List<String> jokeMarkers;
	final List<String> hardEvidence;
	final double suspectedIncidentMaxUrgency;
	final List<String> pastMarkers;
	final List<String> liveMarkers;
	final double pastMaxUrgency;
	final List<String> plannedMarkers;
	final double plannedMaxUrgency;
	final double chatterMaxUrgency;
	/** DEV-12: phrases rewritten to English before classifying (romanised Hindi/Gujarati, common typos), longest first. */
	final Map<String, String> aliases = new LinkedHashMap<>();
	/** DEV-12: negators that come after the word they negate ("down nathi" = "not down"). */
	final List<String> postpositionNegators;

	Lexicons() {
		JsonNode et = read("lexicon/event-types.json");
		JsonNode defaults = et.get("default_priors");
		defaultUrgencyPrior = defaults == null ? 0.1 : defaults.get("urgency").asDouble();
		defaultActionPrior = defaults == null ? 0.05 : defaults.get("actionability").asDouble();
		et.get("types").properties().forEach(e -> types.put(e.getKey(),
				new TypeCues(e.getValue().get("weight").asDouble(), e.getValue().get("cues").valueStream().map(JsonNode::asString).toList(),
						e.getValue().has("urgency_prior") ? e.getValue().get("urgency_prior").asDouble() : defaultUrgencyPrior,
						e.getValue().has("actionability_prior") ? e.getValue().get("actionability_prior").asDouble() : defaultActionPrior,
						e.getValue().has("negative_cues") ? e.getValue().get("negative_cues").valueStream().map(JsonNode::asString).toList() : List.of())));
		defaultType = et.get("default_type").asString();
		JsonNode u = read("lexicon/urgency.json");
		urgencyBase = u.get("urgency").get("base").asDouble();
		u.get("urgency").get("terms").properties().forEach(e -> urgencyTerms.put(e.getKey(), e.getValue().asDouble()));
		u.get("urgency").get("dampeners").properties().forEach(e -> dampeners.put(e.getKey(), e.getValue().asDouble()));
		actionBase = u.get("actionability").get("base").asDouble();
		u.get("actionability").get("terms").properties().forEach(e -> actionTerms.put(e.getKey(), e.getValue().asDouble()));
		directMentionBonus = u.get("actionability").get("direct_mention_bonus").asDouble();
		if (u.get("actionability").has("dampeners")) {
			u.get("actionability").get("dampeners").properties().forEach(e -> actionDampeners.put(e.getKey(), e.getValue().asDouble()));
		}
		read("policy/policy-v1.json").get("significance_prior").properties()
				.forEach(e -> significance.put(e.getKey(), e.getValue().asDouble()));
		JsonNode c = read("lexicon/context.json");
		negationWindow = c.get("negation_window").asInt();
		negators = strings(c.get("negators"));
		negatorExceptions = strings(c.get("negator_exceptions"));
		hypotheticalPenalty = c.get("hypothetical_markers").get("penalty").asDouble();
		hypotheticalMaxUrgency = c.get("hypothetical_markers").get("max_urgency").asDouble();
		hypotheticalLeading = strings(c.get("hypothetical_markers").get("leading_tokens"));
		hypotheticalPhrases = strings(c.get("hypothetical_markers").get("phrases"));
		injectionMarkers = strings(c.get("injection_markers"));
		injectionMaxUrgency = c.get("injection_max_urgency").asDouble();
		jokeMarkers = strings(c.get("joke_markers"));
		hardEvidence = strings(c.get("hard_evidence"));
		suspectedIncidentMaxUrgency = c.get("suspected_incident_max_urgency").asDouble();
		pastMarkers = strings(c.get("past_markers"));
		liveMarkers = strings(c.get("live_markers"));
		pastMaxUrgency = c.get("past_max_urgency").asDouble();
		plannedMarkers = strings(c.get("planned_markers"));
		plannedMaxUrgency = c.get("planned_max_urgency").asDouble();
		chatterMaxUrgency = c.get("chatter_max_urgency").asDouble();
		java.util.List<Map.Entry<String, String>> al = new java.util.ArrayList<>();
		if (c.has("aliases")) {
			c.get("aliases").get("phrases").properties().forEach(e -> al.add(Map.entry(e.getKey(), e.getValue().asString())));
		}
		al.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
		al.forEach(e -> aliases.put(e.getKey(), e.getValue()));
		postpositionNegators = c.has("postposition_negators") ? strings(c.get("postposition_negators")) : List.of();
	}

	private static List<String> strings(JsonNode array) {
		return array.valueStream().map(JsonNode::asString).toList();
	}

	private static JsonNode read(String path) {
		try (InputStream in = new ClassPathResource(path).getInputStream()) {
			return JsonMapper.builder().build().readTree(in);
		}
		catch (IOException e) {
			throw new IllegalStateException("missing " + path, e);
		}
	}
}
