package app.attention.understanding;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * ChatGPT as the writer (P69), over OpenAI's Chat Completions API ({@code POST /v1/chat/completions}, contract read on
 * developers.openai.com 2026-12-17): instructions as a {@code developer} message, strict JSON-schema output, no reasoning
 * by default, no retries (the circuit breaker and the rules handle failures). Plain JDK HTTP: no extra libraries.
 */
final class OpenAiGateway implements WriterGateway {

	private final ModelProperties.OpenAi config;
	private final ModelUsage usage;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1000)).build();
	private final JsonMapper json = JsonMapper.builder().build();
	private final URI endpoint;

	OpenAiGateway(ModelProperties.OpenAi config, ModelUsage usage) {
		this.config = config;
		this.usage = usage;
		this.endpoint = URI.create(config.baseUrl().replaceAll("/+$", "") + "/v1/chat/completions");
	}

	/** DEV-17: the free model list tells a rejected key (401) from a working one. */
	@Override
	public ProviderHealth check(Duration timeout) {
		return ProviderHealth.get(config.baseUrl().replaceAll("/+$", "") + "/v1/models", timeout, "Authorization", "Bearer " + config.apiKey());
	}

	@Override
	public String provider() {
		return "openai";
	}

	@Override
	public String model() {
		return config.model();
	}

	@Override
	public String ask(Ask ask, Duration timeout) {
		HttpResponse<String> response;
		CompletableFuture<HttpResponse<String>> pending = null;
		try {
			HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
					.header("Authorization", "Bearer " + config.apiKey())
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(ask)), StandardCharsets.UTF_8))
					.build();
			// The request timeout stops counting once the headers arrive; this one covers the whole answer, body included.
			pending = http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			response = pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException e) {
			pending.cancel(true);
			throw new DecisionModel.ModelUnavailable("timeout");
		}
		catch (ExecutionException e) {
			throw new DecisionModel.ModelUnavailable(e.getCause() == null ? "failed" : e.getCause().getClass().getSimpleName());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new DecisionModel.ModelUnavailable("interrupted");
		}
		catch (RuntimeException e) {
			throw new DecisionModel.ModelUnavailable(e.getClass().getSimpleName());   // e.g. a base URL without https://
		}
		if (response.statusCode() / 100 != 2) {
			throw new DecisionModel.ModelUnavailable("HTTP " + response.statusCode());
		}
		return answer(response.body());
	}

	Map<String, Object> body(Ask ask) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("name", ask.purpose());
		schema.put("strict", true);
		schema.put("schema", ask.schema());
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", config.model());
		body.put("messages", List.of(Map.of("role", "developer", "content", ask.system()), Map.of("role", "user", "content", ask.user())));
		body.put("max_completion_tokens", ask.maxTokens());
		body.put("reasoning_effort", config.reasoningEffort());
		body.put("response_format", Map.of("type", "json_schema", "json_schema", schema));
		return body;
	}

	private String answer(String body) {
		JsonNode choice, message;
		try {
			JsonNode root = json.readTree(body);
			JsonNode u = root.path("usage");
			usage.record("openai", u.path("prompt_tokens").asLong(0), u.path("completion_tokens").asLong(0));
			choice = root.get("choices").get(0);
			message = choice.get("message");
			if (message == null) {
				throw new DecisionModel.ModelUnavailable("malformed answer");
			}
		}
		catch (DecisionModel.ModelUnavailable e) {
			throw e;
		}
		catch (RuntimeException e) {
			throw new DecisionModel.ModelUnavailable("malformed answer");
		}
		String finish = choice.path("finish_reason").asString("");
		if ("length".equals(finish)) {
			throw new DecisionModel.ModelUnavailable("answer cut off");
		}
		JsonNode refusal = message.get("refusal");
		if ("content_filter".equals(finish) || (refusal != null && !refusal.isNull())) {
			throw new DecisionModel.ModelUnavailable("refused");
		}
		JsonNode content = message.get("content");
		if (content == null || !content.isString() || content.asString().isBlank()) {
			throw new DecisionModel.ModelUnavailable("empty answer");
		}
		return content.asString();
	}
}
