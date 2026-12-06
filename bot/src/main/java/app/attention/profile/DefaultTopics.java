package app.attention.profile;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Default topic ids from the M0 lexicon (bot/contracts/lexicon/topics.json, packaged as classpath:lexicon/). */
@Component
public class DefaultTopics {

	private final List<String> ids;
	private final Map<String, List<String>> terms = new HashMap<>();

	DefaultTopics() throws IOException {
		try (InputStream in = new ClassPathResource("lexicon/topics.json").getInputStream()) {
			JsonNode topics = JsonMapper.builder().build().readTree(in).get("topics");
			this.ids = topics.propertyNames().stream().sorted().toList();
			topics.properties().forEach(e -> terms.put(e.getKey(), e.getValue().valueStream().map(JsonNode::asString).toList()));
		}
	}

	/** Lowercase match terms of a topic, e.g. redis → [redis, cache, cache hit, cache miss]. */
	public List<String> terms(String topic) {
		return terms.getOrDefault(topic, List.of());
	}

	public List<String> ids() {
		return ids;
	}

	public boolean contains(String id) {
		return ids.contains(id);
	}
}
