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
