package app.attention.understanding;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Scores the classifier on a labeled set (golden or development). */
record ClassifierScore(int n, int type, int topics, int urgency, int action, List<String> misses) {

	static String band(double v) {
		return v >= 0.8 ? "HIGH" : v >= 0.4 ? "MEDIUM" : "LOW";
	}

	static ClassifierScore of(SignalClassifier c, String file) throws Exception {
		JsonNode cases = JsonMapper.builder().build().readTree(Path.of(file).toFile()).get("cases");
		int n = 0, type = 0, topics = 0, urgency = 0, action = 0;
		List<String> wrong = new ArrayList<>();
		for (JsonNode k : cases) {
			n++;
			JsonNode exp = k.get("expected");
			String id = k.get("id").asString();
			EventSignals s = c.classify(k.get("text").asString(), k.has("mentions_personas"));
			Set<String> acceptable = new HashSet<>(List.of(exp.get("event_type").asString()));
			if (exp.has("acceptable_event_types")) {
				exp.get("acceptable_event_types").forEach(t -> acceptable.add(t.asString()));
			}
			if (acceptable.contains(s.eventType())) type++; else wrong.add(id + " type " + s.eventType() + "≠" + acceptable + "  «" + k.get("text").asString() + "»");
			if (s.topics().containsAll(exp.get("topics").valueStream().map(JsonNode::asString).toList())) topics++;
			else wrong.add(id + " topics " + s.topics() + "⊉" + exp.get("topics") + "  «" + k.get("text").asString() + "»");
			if (band(s.urgency()).equals(exp.get("urgency").asString())) urgency++;
			else wrong.add(id + " urgency " + s.urgency() + "≠" + exp.get("urgency").asString() + "  «" + k.get("text").asString() + "»");
			if (band(s.actionability()).equals(exp.get("actionability").asString())) action++;
			else wrong.add(id + " action " + s.actionability() + "≠" + exp.get("actionability").asString() + "  «" + k.get("text").asString() + "»");
		}
		return new ClassifierScore(n, type, topics, urgency, action, wrong);
	}

	String summary(String name) {
		return "%s (n=%d): type %d (%.0f%%), topics %d (%.0f%%), urgency %d (%.0f%%), actionability %d (%.0f%%)".formatted(name, n,
				type, 100.0 * type / n, topics, 100.0 * topics / n, urgency, 100.0 * urgency / n, action, 100.0 * action / n);
	}
}
