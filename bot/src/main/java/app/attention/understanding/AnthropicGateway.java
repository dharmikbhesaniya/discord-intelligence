package app.attention.understanding;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.RequestOptions;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.ThinkingConfigDisabled;

/**
 * Claude as the writer, over the official Anthropic Java SDK: structured JSON output, low effort, no retries (the circuit
 * breaker and the rules handle failures), and the instructions marked for prompt caching.
 */
final class AnthropicGateway implements WriterGateway {

	private final AnthropicClient client;
	private final ModelProperties.Claude config;
	private final String model;
	private final ModelUsage usage;

	AnthropicGateway(ModelProperties.Claude config, Duration timeout, ModelUsage usage) {
		this.config = config;
		this.client = AnthropicOkHttpClient.builder().apiKey(config.apiKey()).baseUrl(config.baseUrl()).timeout(timeout).maxRetries(0).build();
		this.model = config.model();
		this.usage = usage;
	}

	/** DEV-17: the free model list tells a rejected key (401) from a working one. */
	@Override
	public ProviderHealth check(Duration timeout) {
		return ProviderHealth.get(config.baseUrl().replaceAll("/+$", "") + "/v1/models", timeout, "x-api-key", config.apiKey(),
				"anthropic-version", "2023-06-01");
	}

	@Override
	public String provider() {
		return "claude";
	}

	@Override
	public String model() {
		return model;
	}

	@Override
	public String ask(Ask ask, Duration timeout) {
		Message response;
		try {
			response = client.messages().create(params(ask), RequestOptions.builder().timeout(timeout).build());
		}
		catch (RuntimeException e) {
			throw new DecisionModel.ModelUnavailable(e.getClass().getSimpleName());   // timeouts, 429/5xx, bad key
		}
		usage.record("claude", response.usage().inputTokens(), response.usage().outputTokens());
		StopReason stop = response.stopReason().orElse(null);
		if (StopReason.REFUSAL.equals(stop)) {
			throw new DecisionModel.ModelUnavailable("refused");
		}
		if (StopReason.MAX_TOKENS.equals(stop)) {
			throw new DecisionModel.ModelUnavailable("answer cut off");
		}
		String text = response.content().stream().flatMap(b -> b.text().stream()).map(TextBlock::text).collect(Collectors.joining());
		if (text.isBlank()) {
			throw new DecisionModel.ModelUnavailable("empty answer");
		}
		return text;
	}

	MessageCreateParams params(Ask ask) {
		JsonOutputFormat.Schema.Builder schema = JsonOutputFormat.Schema.builder();
		for (Map.Entry<String, Object> e : ask.schema().entrySet()) {
			schema.putAdditionalProperty(e.getKey(), JsonValue.from(e.getValue()));
		}
		MessageCreateParams.Builder b = MessageCreateParams.builder()
				.model(model)
				.maxTokens(ask.maxTokens())
				.systemOfTextBlockParams(List.of(TextBlockParam.builder().text(ask.system())
						.cacheControl(CacheControlEphemeral.builder().build()).build()))
				.outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW)
						.format(JsonOutputFormat.builder().schema(schema.build()).build()).build())
				.addUserMessage(ask.user());
		// Short, latency-sensitive answers: Haiku may skip thinking (allowed at low effort). Other models reject a
		// disabled setting, so they keep their default and the low effort keeps thinking short.
		if (model.startsWith("claude-haiku")) {
			b.thinking(ThinkingConfigDisabled.builder().build());
		}
		return b.build();
	}
}
