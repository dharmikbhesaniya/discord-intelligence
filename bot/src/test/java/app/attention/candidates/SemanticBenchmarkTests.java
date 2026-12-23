package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import app.attention.profile.Profile;
import app.attention.text.FuzzyTerms;
import app.attention.text.Tokens;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * DEV-30 (FUT-07): the rules baseline vs the local fuzzy matcher on the frozen held-out set (contracts/semantic) and on the
 * 1,000-message corpus (false matches). Deterministic, offline. The numbers are pinned here and copied to the report.
 */
class SemanticBenchmarkTests {

	static final JsonMapper JSON = JsonMapper.builder().build();

	record Case(String id, String split, String kind, String text, Set<String> topics) {
	}

	record Score(int tp, int fp, int fn, int negativesHit, int negatives) {

		double precision() {
			return tp + fp == 0 ? 1 : (double) tp / (tp + fp);
		}

		double recall() {
			return tp + fn == 0 ? 1 : (double) tp / (tp + fn);
		}

		double f1() {
			return precision() + recall() == 0 ? 0 : 2 * precision() * recall() / (precision() + recall());
		}
	}

	static Map<String, List<String>> terms() throws Exception {
		JsonNode t = JSON.readTree(Files.readString(Path.of("contracts/lexicon/topics.json"))).get("topics");
		Map<String, List<String>> out = new LinkedHashMap<>();
		t.properties().forEach(e -> out.put(e.getKey(), e.getValue().valueStream().map(JsonNode::asString).toList()));
		return out;
	}

	static List<Case> cases() throws Exception {
		List<Case> out = new ArrayList<>();
		for (JsonNode c : JSON.readTree(Files.readString(Path.of("contracts/semantic/topic-meaning.json"))).get("cases")) {
			out.add(new Case(c.get("id").asString(), c.get("split").asString(), c.get("kind").asString(), c.get("text").asString(),
					new LinkedHashSet<>(c.get("topics").valueStream().map(JsonNode::asString).toList())));
		}
		return out;
	}

	/** The real rule matching: one member who watches every topic. */
	static Function<String, Set<String>> rules(Map<String, List<String>> terms) {
		Profile all = new Profile(new LinkedHashSet<>(terms.keySet()), Set.of(), List.of(), List.of(), Map.of(), Set.of());
		RuleIndex index = RuleIndex.compile(Set.of(1L), Map.of(1L, all), t -> terms.getOrDefault(t, List.of()));
		return text -> {
			Set<String> out = new LinkedHashSet<>();
			for (RuleIndex.Target target : index.phrases.scan(Tokens.of(text))) {
				if (target.kind() == RuleIndex.Kind.TOPIC) {
					out.add(target.label());
				}
			}
			return out;
		};
	}

	static Score score(List<Case> cases, Function<String, Set<String>> method) {
		int tp = 0, fp = 0, fn = 0, negHit = 0, neg = 0;
		for (Case c : cases) {
			Set<String> got = method.apply(c.text());
			for (String t : got) {
				if (c.topics().contains(t)) tp++;
				else fp++;
			}
			for (String t : c.topics()) {
				if (!got.contains(t)) fn++;
			}
			if (c.topics().isEmpty()) {
				neg++;
				if (!got.isEmpty()) negHit++;
			}
		}
		return new Score(tp, fp, fn, negHit, neg);
	}

	/** Corpus messages where a method adds a topic the labels don't have (false matches on realistic chat). */
	static int corpusFalseMatches(Function<String, Set<String>> method) throws Exception {
		int bad = 0;
		for (String line : Files.readAllLines(Path.of("contracts/corpus/corpus.jsonl"))) {
			JsonNode r = JSON.readTree(line);
			if (!"CREATE".equals(r.get("op").asString())) continue;
			Set<String> labels = new java.util.HashSet<>(r.get("labels").get("topics").valueStream().map(JsonNode::asString).toList());
			if (method.apply(r.get("text").asString()).stream().anyMatch(t -> !labels.contains(t))) bad++;
		}
		return bad;
	}

	@Test
	void rulesVersusLocalFuzzyOnTheFrozenSet_DEV30() throws Exception {
		var terms = terms();
		var rules = rules(terms);
		Function<String, Set<String>> fuzzy = text -> {
			Set<String> out = new LinkedHashSet<>(rules.apply(text));
			out.addAll(FuzzyTerms.topics(text, terms));
			return out;
		};
		List<Case> holdout = cases().stream().filter(c -> c.split().equals("holdout")).toList();
		Map<String, Score> byMethod = new LinkedHashMap<>();
		byMethod.put("rules", score(holdout, rules));
		byMethod.put("rules+fuzzy", score(holdout, fuzzy));
		Map<String, Map<String, Score>> byKind = new LinkedHashMap<>();
		for (String kind : List.of("variant", "paraphrase", "negative")) {
			var subset = holdout.stream().filter(c -> c.kind().equals(kind)).toList();
			byKind.put(kind, Map.of("rules", score(subset, rules), "rules+fuzzy", score(subset, fuzzy)));
		}
		int corpusRules = corpusFalseMatches(rules), corpusFuzzy = corpusFalseMatches(fuzzy);

		Map<String, Object> report = new LinkedHashMap<>();
		byMethod.forEach((k, s) -> report.put(k, Map.of("precision", round(s.precision()), "recall", round(s.recall()), "f1", round(s.f1()),
				"negatives_hit", s.negativesHit() + "/" + s.negatives())));
		Map<String, Object> kinds = new LinkedHashMap<>();
		byKind.forEach((k, m) -> kinds.put(k, Map.of("rules_recall", round(m.get("rules").recall()), "fuzzy_recall", round(m.get("rules+fuzzy").recall()),
				"rules_fp", m.get("rules").fp(), "fuzzy_fp", m.get("rules+fuzzy").fp())));
		report.put("by_kind", kinds);
		report.put("corpus_messages_with_a_false_topic", Map.of("rules", corpusRules, "rules+fuzzy", corpusFuzzy));
		Files.createDirectories(Path.of("target/benchmarks"));
		Files.writeString(Path.of("target/benchmarks/semantic-local.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
		System.out.println("DEV-30 semantic benchmark (holdout): " + JSON.writeValueAsString(report));


		// Pinned (2026-12-23, frozen set v1). The local fuzzy matcher finds the "variant" cases but adds false matches on
		// unrelated chat and on the corpus, so it is NOT adopted (decision rule: a clear win without added false matches).
		Score r = byMethod.get("rules"), f = byMethod.get("rules+fuzzy");
		assertThat(round(r.f1())).isEqualTo(0.226);
		assertThat(round(f.f1())).isEqualTo(0.395);
		assertThat(round(byKind.get("variant").get("rules").recall())).isEqualTo(0.267);
		assertThat(round(byKind.get("variant").get("rules+fuzzy").recall())).isEqualTo(0.933);
		assertThat(round(byKind.get("paraphrase").get("rules+fuzzy").recall())).as("no synonyms without a model").isEqualTo(0.1);
		assertThat(r.negativesHit() + "/" + f.negativesHit()).as("unrelated chat matched: rules / fuzzy").isEqualTo("1/4");
		assertThat(corpusRules + "/" + corpusFuzzy).as("corpus messages with a topic the labels don't have").isEqualTo("305/455");
	}

	static double round(double d) {
		return Math.round(d * 1000) / 1000.0;
	}

	@Test
	void fuzzyFindsFormsTyposAndSplitsButNotShortOrUnrelatedWords_DEV30() throws Exception {
		var terms = terms();
		assertThat(FuzzyTerms.topics("Deploying the new checkout now", terms)).contains("deploy");
		assertThat(FuzzyTerms.topics("The kubernets upgrade broke the ingress", terms)).contains("kubernetes");
		assertThat(FuzzyTerms.topics("The back-end team is refactoring", terms)).contains("backend");
		assertThat(FuzzyTerms.topics("I need some rest after this week", terms)).as("short words: exact only").isEmpty();
		assertThat(FuzzyTerms.topics("Production Redis is down", terms)).as("exact matches are the rules' job").doesNotContain("redis");
	}
}
