package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class JevModelTests {

	static final List<String> TYPES = Understanding.allowedTypes();
	FakeJevServer server;
	JevModel jev;

	@BeforeEach
	void setUp() throws Exception {
		server = new FakeJevServer();
		jev = new JevModel(new ModelProperties.Jev(server.baseUrl(), "jev-latest", "test-key"), Duration.ofMillis(300));
	}

	@AfterEach
	void tearDown() {
		server.close();
	}

	DecisionModel.ModelSignals call(String text) {
		return jev.evaluate(new DecisionModel.ModelRequest(text, TYPES), Duration.ofMillis(300));
	}

	@Test
	void sendsTheDocumentedRequestShapeWithBearerAuth() throws Exception {
		server.response = FakeJevServer.answer("INCIDENT", 0.91, 3, 1);
		call("redis is down");
		assertThat(server.lastAuth.get()).isEqualTo("Bearer test-key");
		JsonNode body = JsonMapper.builder().build().readTree(server.lastBody.get());
		assertThat(body.get("model").asString()).isEqualTo("jev-latest");
		assertThat(body.get("state").get("message").asString()).isEqualTo("redis is down");
		JsonNode q = body.get("questions");
		assertThat(q.get("event_type").get("type").asString()).isEqualTo("choice");
		assertThat(q.get("event_type").get("criteria").has("INCIDENT")).isTrue();
		assertThat(q.get("urgency").get("type").asString()).isEqualTo("score");
		assertThat(q.get("urgency").get("criteria").size()).isEqualTo(4);
		assertThat(q.get("actionability").get("criteria").size()).isEqualTo(4);
	}

	@Test
	void parsesAndNormalisesAnswers() {
		server.response = FakeJevServer.answer("INCIDENT", 0.91, 3, 1.5);
		DecisionModel.ModelSignals s = call("redis is down");
		assertThat(s.eventType()).isEqualTo("INCIDENT");
		assertThat(s.urgency()).isEqualTo(1.0);
		assertThat(s.actionability()).isEqualTo(0.5);
		assertThat(s.confidence()).isEqualTo(0.91);
		assertThat(s.modelVersion()).isEqualTo("jev-1.14.0");
	}

	@Test
	void rejectsAnswersOutsideTheSchema_V_AI_03() {
		server.response = FakeJevServer.answer("PARTY", 0.9, 1, 1);
		assertThatThrownBy(() -> call("x")).isInstanceOf(DecisionModel.ModelUnavailable.class);
		server.response = FakeJevServer.answer("INCIDENT", 1.7, 1, 1);
		assertThatThrownBy(() -> call("x")).isInstanceOf(DecisionModel.ModelUnavailable.class);
		server.response = FakeJevServer.answer("INCIDENT", 0.9, 9, 1);
		assertThatThrownBy(() -> call("x")).isInstanceOf(DecisionModel.ModelUnavailable.class);
		server.response = "{not json";
		assertThatThrownBy(() -> call("x")).isInstanceOf(DecisionModel.ModelUnavailable.class);
	}

	@Test
	void httpErrorsAndRateLimitsMeanUnavailable() {
		for (int status : new int[] { 401, 422, 429, 500, 529 }) {
			server.status = status;
			server.response = "{\"error\":\"x\"}";
			assertThatThrownBy(() -> call("x")).as("HTTP " + status).isInstanceOf(DecisionModel.ModelUnavailable.class);
		}
	}

	@Test
	void slowAnswersTimeOutQuickly_V_AI_04() {
		server.response = FakeJevServer.answer("INCIDENT", 0.9, 3, 1);
		server.delayMs = 2000;
		long start = System.nanoTime();
		assertThatThrownBy(() -> call("x")).isInstanceOf(DecisionModel.ModelUnavailable.class);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1500));
	}
}
