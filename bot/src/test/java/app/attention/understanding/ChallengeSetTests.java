package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Challenge set (contracts/challenge): tricky phrasings labeled before tuning. Tune-split misses are printed; holdout
 * misses only with {@code -Dchallenge.showHoldout=true}, so holdout cases aren't tuned against.
 */
class ChallengeSetTests {

	static final List<String> BANDS = List.of("LOW", "MEDIUM", "HIGH");

	static String band(double u) {
		return u < 0.4 ? "LOW" : u < 0.8 ? "MEDIUM" : "HIGH";
	}

	record Result(int tunePass, int tuneTotal, int holdoutPass, int holdoutTotal, List<String> tuneMisses, List<String> holdoutMisses,
			int holdout2Pass, int holdout2Total, List<String> holdout2Misses) {
	}

	static Result run() throws Exception {
		SignalClassifier c = new SignalClassifier(ModelIntegrationTests.topics());
		JsonNode root = JsonMapper.builder().build().readTree(Files.readString(Path.of("contracts/challenge/understanding-challenge.json")));
		int tp = 0, tt = 0, hp = 0, ht = 0, h2p = 0, h2t = 0;
		List<String> tm = new ArrayList<>(), hm = new ArrayList<>(), h2m = new ArrayList<>();
		for (JsonNode k : root.get("cases")) {
			String text = k.get("text").asString();
			EventSignals s = c.classify(text, k.has("mentions_someone") && k.get("mentions_someone").asBoolean());
			JsonNode e = k.get("expect");
			List<String> problems = new ArrayList<>();
			if (e.has("event_type")) {
				List<String> ok = e.get("event_type").valueStream().map(JsonNode::asString).toList();
				if (!ok.contains(s.eventType())) {
					problems.add("type " + s.eventType() + "∉" + ok);
				}
			}
			String b = band(s.urgency());
			if (e.has("urgency") && !b.equals(e.get("urgency").asString())) {
				problems.add("urgency " + b + "(" + s.urgency() + ")≠" + e.get("urgency").asString());
			}
			if (e.has("urgency_max") && BANDS.indexOf(b) > BANDS.indexOf(e.get("urgency_max").asString())) {
				problems.add("urgency " + b + "(" + s.urgency() + ")>" + e.get("urgency_max").asString());
			}
			if (e.has("urgency_min") && BANDS.indexOf(b) < BANDS.indexOf(e.get("urgency_min").asString())) {
				problems.add("urgency " + b + "(" + s.urgency() + ")<" + e.get("urgency_min").asString());
			}
			String split = k.get("split").asString();
			boolean tune = "tune".equals(split);
			String line = k.get("id").asString() + " [" + k.get("phenomenon").asString() + "] " + String.join("; ", problems) + "  «" + text + "»";
			if (tune) {
				tt++;
				if (problems.isEmpty()) tp++; else tm.add(line);
			}
			else if ("holdout2".equals(split)) {
				h2t++;
				if (problems.isEmpty()) h2p++; else h2m.add(line);
			}
			else {
				ht++;
				if (problems.isEmpty()) hp++; else hm.add(line);
			}
		}
		return new Result(tp, tt, hp, ht, tm, hm, h2p, h2t, h2m);
	}

	@Test
	void measureChallengeSet() throws Exception {
		Result r = run();
		System.out.printf("CHALLENGE tune %d/%d, holdout %d/%d, holdout2 %d/%d%n", r.tunePass(), r.tuneTotal(), r.holdoutPass(), r.holdoutTotal(),
				r.holdout2Pass(), r.holdout2Total());
		r.tuneMisses().forEach(m -> System.out.println("  TUNEMISS " + m));
		if (Boolean.getBoolean("challenge.showHoldout")) {
			r.holdoutMisses().forEach(m -> System.out.println("  HOLDOUTMISS " + m));
			r.holdout2Misses().forEach(m -> System.out.println("  HOLDOUT2MISS " + m));
		}
		assertThat(r.tuneTotal() + r.holdoutTotal() + r.holdout2Total()).isEqualTo(60);
		// Floors measured 2026-12-16. Before the context rules: tune 18/26, holdout 7/20.
		assertThat(r.tunePass()).isGreaterThanOrEqualTo(26);
		assertThat(r.holdoutPass()).isGreaterThanOrEqualTo(20);
		assertThat(r.holdout2Pass()).isGreaterThanOrEqualTo(11);
	}
}
