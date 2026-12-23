package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * DEV-30 (FUT-07), live and paid, run only on request: OpenAI text embeddings on the same frozen synthetic set and the
 * synthetic corpus (never real messages). The threshold is chosen on the "tune" split only, then the "holdout" split is
 * scored. Nothing is stored.
 *
 *   OPENAI_API_KEY=… ./mvnw test -Dtest=SemanticEmbeddingsLiveTests -Dsurefire.excludedGroups=none
 */
@Tag("live")
class SemanticEmbeddingsLiveTests {

	static final String MODEL = "text-embedding-3-small";
	int tokens;

	List<double[]> embed(String key, List<String> texts) throws Exception {
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		List<double[]> out = new ArrayList<>();
		for (int from = 0; from < texts.size(); from += 500) {
			List<String> batch = texts.subList(from, Math.min(texts.size(), from + 500));
			String body = SemanticBenchmarkTests.JSON.writeValueAsString(Map.of("model", MODEL, "input", batch));
			HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("https://api.openai.com/v1/embeddings"))
					.timeout(Duration.ofSeconds(60)).header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
			assertThat(r.statusCode()).as("OpenAI embeddings HTTP status").isEqualTo(200);
			JsonNode json = SemanticBenchmarkTests.JSON.readTree(r.body());
			tokens += json.get("usage").get("total_tokens").asInt();
			for (JsonNode d : json.get("data")) {
				double[] v = d.get("embedding").valueStream().mapToDouble(JsonNode::asDouble).toArray();
				out.add(v);
			}
		}
		return out;
	}

	static double cosine(double[] a, double[] b) {
		double dot = 0, na = 0, nb = 0;
		for (int i = 0; i < a.length; i++) {
			dot += a[i] * b[i];
			na += a[i] * a[i];
			nb += b[i] * b[i];
		}
		return dot / Math.sqrt(na * nb);
	}

	@Test
	void openAiEmbeddingsVersusRules_DEV30() throws Exception {
		String key = System.getenv("OPENAI_API_KEY");
		Assumptions.assumeTrue(key != null && !key.isBlank(), "needs OPENAI_API_KEY");
		var terms = SemanticBenchmarkTests.terms();
		var cases = SemanticBenchmarkTests.cases();
		List<String> topics = new ArrayList<>(terms.keySet());
		List<String> corpus = new ArrayList<>();
		List<Set<String>> corpusLabels = new ArrayList<>();
		for (String line : Files.readAllLines(Path.of("contracts/corpus/corpus.jsonl"))) {
			JsonNode r = SemanticBenchmarkTests.JSON.readTree(line);
			if ("CREATE".equals(r.get("op").asString())) {
				corpus.add(r.get("text").asString());
				corpusLabels.add(new java.util.HashSet<>(r.get("labels").get("topics").valueStream().map(JsonNode::asString).toList()));
			}
		}
		List<String> all = new ArrayList<>();
		topics.forEach(t -> all.add(t + ": " + String.join(", ", terms.get(t))));
		cases.forEach(c -> all.add(c.text()));
		all.addAll(corpus);
		List<double[]> v = embed(key, all);
		Map<String, double[]> topicVec = new LinkedHashMap<>();
		for (int i = 0; i < topics.size(); i++) topicVec.put(topics.get(i), v.get(i));
		Map<String, double[]> textVec = new java.util.HashMap<>();
		for (int i = 0; i < cases.size(); i++) textVec.put(cases.get(i).text(), v.get(topics.size() + i));
		for (int i = 0; i < corpus.size(); i++) textVec.put(corpus.get(i), v.get(topics.size() + cases.size() + i));

		java.util.function.DoubleFunction<Function<String, Set<String>>> at = threshold -> text -> {
			double[] x = textVec.get(text);
			return topicVec.entrySet().stream().map(e -> Map.entry(e.getKey(), cosine(x, e.getValue())))
					.filter(e -> e.getValue() >= threshold).sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(2)
					.map(Map.Entry::getKey).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
		};
		var tune = cases.stream().filter(c -> c.split().equals("tune")).toList();
		var holdout = cases.stream().filter(c -> c.split().equals("holdout")).toList();
		double best = 0, bestF1 = -1;
		for (int t = 15; t <= 70; t++) {
			double f1 = SemanticBenchmarkTests.score(tune, at.apply(t / 100.0)).f1();
			if (f1 > bestF1) {
				bestF1 = f1;
				best = t / 100.0;
			}
		}
		var rules = SemanticBenchmarkTests.rules(terms);
		var emb = at.apply(best);
		Function<String, Set<String>> both = text -> {
			Set<String> s = new LinkedHashSet<>(rules.apply(text));
			s.addAll(emb.apply(text));
			return s;
		};
		Map<String, Object> report = new LinkedHashMap<>();
		report.put("model", MODEL);
		report.put("threshold_from_tune", best);
		for (var m : Map.of("rules", rules, "embeddings", emb, "rules+embeddings", both).entrySet()) {
			var s = SemanticBenchmarkTests.score(holdout, m.getValue());
			Map<String, Object> kinds = new LinkedHashMap<>();
			for (String kind : List.of("variant", "paraphrase")) {
				kinds.put(kind + "_recall", SemanticBenchmarkTests.round(SemanticBenchmarkTests.score(
						holdout.stream().filter(c -> c.kind().equals(kind)).toList(), m.getValue()).recall()));
			}
			int corpusBad = 0;
			for (int i = 0; i < corpus.size(); i++) {
				Set<String> labels = corpusLabels.get(i);
				if (m.getValue().apply(corpus.get(i)).stream().anyMatch(t -> !labels.contains(t))) corpusBad++;
			}
			report.put(m.getKey(), Map.of("precision", SemanticBenchmarkTests.round(s.precision()), "recall", SemanticBenchmarkTests.round(s.recall()),
					"f1", SemanticBenchmarkTests.round(s.f1()), "negatives_hit", s.negativesHit() + "/" + s.negatives(), "by_kind", kinds,
					"corpus_messages_with_a_false_topic", corpusBad));
		}
		report.put("tokens", tokens);
		report.put("corpus_messages", corpus.size());
		Files.createDirectories(Path.of("target/benchmarks"));
		Files.writeString(Path.of("target/benchmarks/semantic-embeddings.json"),
				SemanticBenchmarkTests.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
		System.out.println("DEV-30 embeddings benchmark: " + SemanticBenchmarkTests.JSON.writeValueAsString(report));
	}
}
