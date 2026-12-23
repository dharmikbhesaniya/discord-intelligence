package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** P69: ChatGPT as the writer, over OpenAI's Chat Completions API with strict structured output. Local fake server only. */
class OpenAiGatewayTests {

	static final Map<String, Object> SCHEMA = Map.of("type", "object", "properties", Map.of("summary", Map.of("type", "string")),
			"required", List.of("summary"), "additionalProperties", false);
	static final WriterGateway.Ask ASK = new WriterGateway.Ask("summary", "You write summaries.", "<message>\nRedis is down\n</message>",
			SCHEMA, 512);

	HttpServer server;
	final AtomicReference<String> body = new AtomicReference<>();
	final AtomicReference<String> auth = new AtomicReference<>();
	volatile int status = 200;
	volatile String response = "";
	volatile long delayMs = 0;
	/** Send the headers, then stall this long before the body. */
	volatile long bodyStallMs = 0;
	final SimpleMeterRegistry meters = new SimpleMeterRegistry();
	OpenAiGateway gateway;

	@BeforeEach
	void setUp() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/chat/completions", ex -> {
			body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			auth.set(ex.getRequestHeaders().getFirst("Authorization"));
			try {
				Thread.sleep(delayMs);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] out = response.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "application/json");
			if (bodyStallMs > 0) {
				ex.sendResponseHeaders(status, 0);                          // chunked: headers now, body later
				ex.getResponseBody().write(out, 0, 5);
				ex.getResponseBody().flush();
				try {
					Thread.sleep(bodyStallMs);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				ex.getResponseBody().write(out, 5, out.length - 5);
				ex.close();
				return;
			}
			ex.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
			if (out.length > 0) {
				ex.getResponseBody().write(out);
			}
			ex.close();
		});
		server.start();
		gateway = new OpenAiGateway(new ModelProperties.OpenAi("gpt-6-luna", "sk-test-only", "http://127.0.0.1:" + server.getAddress().getPort(),
				"none"), new ModelUsage(meters));
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	static String completion(String finishReason, String content, String refusal) {
		return """
				{"id":"chatcmpl-1","object":"chat.completion","model":"gpt-6-luna","choices":[{"index":0,"finish_reason":"%s",
				 "message":{"role":"assistant","content":%s,"refusal":%s}}],
				 "usage":{"prompt_tokens":312,"completion_tokens":41,"total_tokens":353,"completion_tokens_details":{"reasoning_tokens":0}}}"""
				.formatted(finishReason, content == null ? "null" : JsonMapper.builder().build().writeValueAsString(content),
						refusal == null ? "null" : JsonMapper.builder().build().writeValueAsString(refusal));
	}

	@Test
	void sendsTheDocumentedRequestWithStrictJsonOutput() {
		response = completion("stop", "{\"summary\":\"Redis outage\"}", null);
		assertThat(gateway.ask(ASK, Duration.ofSeconds(3))).isEqualTo("{\"summary\":\"Redis outage\"}");
		JsonNode req = JsonMapper.builder().build().readTree(body.get());
		assertThat(auth.get()).isEqualTo("Bearer sk-test-only");
		assertThat(req.get("model").asString()).isEqualTo("gpt-6-luna");
		assertThat(req.get("messages").get(0).get("role").asString()).isEqualTo("developer");
		assertThat(req.get("messages").get(0).get("content").asString()).isEqualTo("You write summaries.");
		assertThat(req.get("messages").get(1).get("role").asString()).isEqualTo("user");
		assertThat(req.get("messages").get(1).get("content").asString()).contains("Redis is down");
		assertThat(req.get("max_completion_tokens").asInt()).isEqualTo(512);
		assertThat(req.get("reasoning_effort").asString()).isEqualTo("none");
		JsonNode format = req.get("response_format");
		assertThat(format.get("type").asString()).isEqualTo("json_schema");
		assertThat(format.get("json_schema").get("name").asString()).isEqualTo("summary");
		assertThat(format.get("json_schema").get("strict").asBoolean()).isTrue();
		assertThat(format.get("json_schema").get("schema").get("additionalProperties").asBoolean()).isFalse();
		assertThat(req.has("temperature")).isFalse();
		assertThat(req.has("n")).isFalse();
		assertThat(gateway.provider()).isEqualTo("openai");
		assertThat(gateway.model()).isEqualTo("gpt-6-luna");
	}

	@Test
	void tokensAreCounted() {
		response = completion("stop", "{\"summary\":\"x\"}", null);
		gateway.ask(ASK, Duration.ofSeconds(3));
		assertThat(meters.counter("attention.model.tokens", "provider", "openai", "direction", "input").count()).isEqualTo(312);
		assertThat(meters.counter("attention.model.tokens", "provider", "openai", "direction", "output").count()).isEqualTo(41);
	}

	@Test
	void cutOffRefusedOrEmptyAnswersMeanUnavailable() {
		response = completion("length", "{\"summ", null);
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).isInstanceOf(DecisionModel.ModelUnavailable.class)
				.hasMessage("answer cut off");
		response = completion("content_filter", null, null);
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).hasMessage("refused");
		response = completion("stop", null, "I can't help with that.");
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).hasMessage("refused");
		response = completion("stop", "  ", null);
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).hasMessage("empty answer");
		response = "not json";
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).hasMessage("malformed answer");
	}

	@Test
	void httpErrorsAndRateLimitsMeanUnavailable() {
		for (int code : new int[] { 400, 401, 429, 500, 503 }) {
			status = code;
			response = "{\"error\":{\"message\":\"nope\"}}";
			assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofSeconds(3))).isInstanceOf(DecisionModel.ModelUnavailable.class)
					.hasMessage("HTTP " + code);
		}
	}

	@Test
	void slowAnswersTimeOut_V_AI_04() {
		delayMs = 1500;
		response = completion("stop", "{\"summary\":\"x\"}", null);
		long start = System.nanoTime();
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofMillis(300))).isInstanceOf(DecisionModel.ModelUnavailable.class);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1300));
	}

	@Test
	void anAnswerThatStallsAfterItsHeadersStillTimesOut_V_AI_04() {
		bodyStallMs = 2000;
		response = completion("stop", "{\"summary\":\"x\"}", null);
		long start = System.nanoTime();
		assertThatThrownBy(() -> gateway.ask(ASK, Duration.ofMillis(300))).isInstanceOf(DecisionModel.ModelUnavailable.class);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1300));
	}

	@Test
	void aBaseUrlWithoutSchemeIsUnavailableNotACrash() {
		OpenAiGateway bad = new OpenAiGateway(new ModelProperties.OpenAi("gpt-6-luna", "sk-test-only", "api.openai.com", "none"),
				new ModelUsage(meters));
		assertThatThrownBy(() -> bad.ask(ASK, Duration.ofMillis(300))).isInstanceOf(DecisionModel.ModelUnavailable.class);
	}

	/** DEV-17: the writer's key is checked with the free model list; 401 rejected, 200 working, no server unreachable. */
	@Test
	void checkTellsARejectedKeyFromAWorkingOne_DEV17() {
		server.createContext("/v1/models", ex -> {
			auth.set(ex.getRequestHeaders().getFirst("Authorization"));
			byte[] out = "{\"data\":[{\"id\":\"gpt-6-luna\"}]}".getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(status, out.length);
			ex.getResponseBody().write(out);
			ex.close();
		});
		assertThat(gateway.check(Duration.ofSeconds(2)).state()).isEqualTo(ProviderHealth.State.WORKING);
		status = 401;
		assertThat(gateway.check(Duration.ofSeconds(2)).state()).isEqualTo(ProviderHealth.State.KEY_REJECTED);
		OpenAiGateway nowhere = new OpenAiGateway(new ModelProperties.OpenAi("gpt-6-luna", "sk-test-only", "http://127.0.0.1:9", "none"),
				new ModelUsage(meters));
		assertThat(nowhere.check(Duration.ofSeconds(2)).state()).isEqualTo(ProviderHealth.State.UNREACHABLE);
	}
}
