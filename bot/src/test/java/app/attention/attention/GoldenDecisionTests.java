package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test: the Java decision table must reproduce every hand-computed golden case in
 * bot/contracts/golden/decision-cases.json exactly (outcome, score, reasons).
 */
class GoldenDecisionTests {

	static final DecisionTable TABLE = new DecisionTable(new Policy());

	static Stream<JsonNode> cases() throws Exception {
		JsonNode doc = JsonMapper.builder().build().readTree(Path.of("contracts/golden/decision-cases.json").toFile());
		assertThat(doc.get("policy_version").asInt()).isEqualTo(TABLE.policyVersion());
		return doc.get("cases").valueStream();
	}

	@ParameterizedTest(name = "{index}")
	@MethodSource("cases")
	void reproducesGoldenCase(JsonNode c) {
		JsonNode in = c.get("input");
		JsonNode user = in.get("user");
		DecisionInput input = new DecisionInput(in.get("event_type").asString(), in.get("U").asDouble(), in.get("A").asDouble(),
				in.get("C").asDouble(), in.get("R").asDouble(), in.get("X").asDouble(),
				in.has("age_minutes") ? in.get("age_minutes").asDouble() : 0,
				in.has("origin") && "BACKFILL".equals(in.get("origin").asString()),
				in.has("escalation") && in.get("escalation").asBoolean(),
				text(user, "enrollment", "OPTED_IN"), bool(user, "can_view", true), bool(user, "rule_never", false),
				bool(user, "rule_always", false), bool(user, "natively_pinged", false), bool(user, "skip_native_pings", true),
				bool(user, "in_quiet_hours", false), bool(user, "cooldown_active", false), bool(user, "hourly_cap_reached", false),
				text(user, "delivery_mode", "IMMEDIATE"));
		DecisionResult r = TABLE.decide(input);
		JsonNode exp = c.get("expected");
		String id = c.get("id").asString() + " " + c.get("description").asString();
		assertThat(r.outcome().name()).as(id).isEqualTo(exp.get("outcome").asString());
		if (exp.has("score")) {
			assertThat(r.score()).as(id + " score").isEqualByComparingTo(new BigDecimal(exp.get("score").toString()));
		}
		List<String> expected = exp.get("reasons").valueStream().map(JsonNode::asString).toList();
		assertThat(r.reasons()).as(id + " reasons").containsAll(expected);
	}

	private static String text(JsonNode n, String f, String d) {
		return n.has(f) ? n.get(f).asString() : d;
	}

	private static boolean bool(JsonNode n, String f, boolean d) {
		return n.has(f) ? n.get(f).asBoolean() : d;
	}
}
