package app.attention.understanding;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Experiment E08 (manual): rules vs. rules+Jev on the 40 synthetic golden understanding cases, against the real
 * TypeSafe API. Runs only when TYPESAFE_API_KEY is set; sends only the synthetic golden texts. Prints a report,
 * asserts nothing (it's a measurement, and the vendor may change answers between versions).
 *
 *   TYPESAFE_API_KEY=... ./mvnw test -Dtest=JevComparisonTests
 */
@EnabledIfEnvironmentVariable(named = "TYPESAFE_API_KEY", matches = ".+")
class JevComparisonTests {

	@Test
	void compareRulesAndJevOnGoldenCases() throws Exception {
		JevModel jev = new JevModel(new ModelProperties.Jev("https://api.typesafe.ai", "jev-1.16.0", System.getenv("TYPESAFE_API_KEY")),
				Duration.ofSeconds(5), new ModelUsage(new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
		SignalClassifier rules = new SignalClassifier(ModelIntegrationTests.topics());
		JsonNode cases = JsonMapper.builder().build().readTree(Path.of("contracts/golden/understanding-cases.json").toFile()).get("cases");
		int n = 0, rType = 0, jType = 0, rUrg = 0, jUrg = 0, rAct = 0, jAct = 0, failures = 0;
		List<Long> latencies = new ArrayList<>();
		for (JsonNode k : cases) {
			n++;
			JsonNode exp = k.get("expected");
			Set<String> ok = new HashSet<>(List.of(exp.get("event_type").asString()));
			if (exp.has("acceptable_event_types")) {
				exp.get("acceptable_event_types").forEach(t -> ok.add(t.asString()));
			}
			String text = k.get("text").asString();
			EventSignals r = rules.classify(text, k.has("mentions_personas"));
			rType += ok.contains(r.eventType()) ? 1 : 0;
			rUrg += band(r.urgency()).equals(exp.get("urgency").asString()) ? 1 : 0;
			rAct += band(r.actionability()).equals(exp.get("actionability").asString()) ? 1 : 0;
			long t0 = System.nanoTime();
			try {
				var s = jev.evaluate(new DecisionModel.ModelRequest(Redactor.redact(text), Understanding.allowedTypes()), Duration.ofSeconds(5));
				latencies.add((System.nanoTime() - t0) / 1_000_000);
				jType += ok.contains(s.eventType()) ? 1 : 0;
				jUrg += band(s.urgency()).equals(exp.get("urgency").asString()) ? 1 : 0;
				jAct += band(s.actionability()).equals(exp.get("actionability").asString()) ? 1 : 0;
			}
			catch (DecisionModel.ModelUnavailable e) {
				failures++;
			}
		}
		Collections.sort(latencies);
		System.out.printf("E08 rules vs Jev on %d golden cases (Jev failures: %d)%n", n, failures);
		System.out.printf("  event type   rules %2d  jev %2d%n  urgency      rules %2d  jev %2d%n  actionable   rules %2d  jev %2d%n",
				rType, jType, rUrg, jUrg, rAct, jAct);
		if (!latencies.isEmpty()) {
			System.out.printf("  jev latency p50 %d ms, p95 %d ms%n", latencies.get(latencies.size() / 2),
					latencies.get(Math.min(latencies.size() - 1, (int) Math.ceil(latencies.size() * 0.95) - 1)));
		}
	}

	static String band(double v) {
		return v >= 0.8 ? "HIGH" : v >= 0.4 ? "MEDIUM" : "LOW";
	}
}
