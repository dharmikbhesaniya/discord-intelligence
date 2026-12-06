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

	record TypeCues(double weight, List<String> cues) {
	}

	final Map<String, TypeCues> types = new LinkedHashMap<>();
	final String defaultType;
	final double urgencyBase;
	final Map<String, Double> urgencyTerms = new LinkedHashMap<>();
	final Map<String, Double> dampeners = new LinkedHashMap<>();
	final double actionBase;
	final Map<String, Double> actionTerms = new LinkedHashMap<>();
	final double directMentionBonus;
	final Map<String, Double> significance = new LinkedHashMap<>();

	Lexicons() {
		JsonNode et = read("lexicon/event-types.json");
		et.get("types").properties().forEach(e -> types.put(e.getKey(),
				new TypeCues(e.getValue().get("weight").asDouble(), e.getValue().get("cues").valueStream().map(JsonNode::asString).toList())));
		defaultType = et.get("default_type").asString();
		JsonNode u = read("lexicon/urgency.json");
		urgencyBase = u.get("urgency").get("base").asDouble();
		u.get("urgency").get("terms").properties().forEach(e -> urgencyTerms.put(e.getKey(), e.getValue().asDouble()));
		u.get("urgency").get("dampeners").properties().forEach(e -> dampeners.put(e.getKey(), e.getValue().asDouble()));
		actionBase = u.get("actionability").get("base").asDouble();
		u.get("actionability").get("terms").properties().forEach(e -> actionTerms.put(e.getKey(), e.getValue().asDouble()));
		directMentionBonus = u.get("actionability").get("direct_mention_bonus").asDouble();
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
