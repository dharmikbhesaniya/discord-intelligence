package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import java.util.Map;

import com.anthropic.models.messages.OutputConfig;
import org.junit.jupiter.api.Test;

/** P68, P69: every writer answer is checked before use (V-AI-03), and Claude requests are shaped as intended. No network. */
class WriterAnswerTests {

	static final ModelUsage USAGE = new ModelUsage(new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
	final AiAssist assist = new AiAssist(null, null, null, null, null);

	@Test
	void ruleIdeasNeedAKnownAction() {
		assertThat(assist.parseIdea("{\"understood\":false}")).isEmpty();
		assertThatThrownBy(() -> assist.parseIdea("{\"understood\":true,\"action\":\"DELETE_ALL\"}"))
				.isInstanceOf(DecisionModel.ModelUnavailable.class);
		var idea = assist.parseIdea("""
				{"understood":true,"name":" QA builds ","phrases":["build failed",""," "],"all_phrases":false,
				 "topics":[],"event_types":["INCIDENT"],"channels":["qa"],"action":"NOTIFY"}""").orElseThrow();
		assertThat(idea.name()).isEqualTo("QA builds");
		assertThat(idea.phrases()).containsExactly("build failed");
	}

	@Test
	void summariesAreOnePlainLineWithoutLinksMentionsOrMarkdown() {
		assertThat(AiAssist.cleanSummary("**Deploy** blocked\nby [QA](https://x.example) — ask @here <@&55> or www.evil.test, discord.gg/abc"))
				.isEqualTo("Deploy blocked by QA — ask @​here or");
		assertThat(AiAssist.cleanSummary("x".repeat(500))).hasSize(AiAssist.SUMMARY_MAX_CHARS).endsWith("…");
		assertThatThrownBy(() -> assist.parseSummary("{\"summary\":3}")).isInstanceOf(DecisionModel.ModelUnavailable.class);
	}

	@Test
	void requestsAreStructuredLowEffortAndCacheTheInstructions() {
		var ask = new WriterGateway.Ask("summary", "instructions", "<message>hi</message>",
				Map.of("type", "object", "properties", Map.of("summary", Map.of("type", "string"))), 512);
		var haiku = new AnthropicGateway(new ModelProperties.Claude("claude-haiku-5-5", "test-only", "https://api.anthropic.com",
				Duration.ofSeconds(10)), Duration.ofSeconds(3), USAGE).params(ask);
		assertThat(haiku.model().asString()).isEqualTo("claude-haiku-5-5");
		assertThat(haiku.thinking().orElseThrow().isDisabled()).isTrue();
		assertThat(haiku.outputConfig().orElseThrow().effort()).contains(OutputConfig.Effort.LOW);
		assertThat(haiku.outputConfig().orElseThrow().format()).isPresent();
		assertThat(haiku.system().orElseThrow().asTextBlockParams().getFirst().cacheControl()).isPresent();
		var opus = new AnthropicGateway(new ModelProperties.Claude("claude-opus-5-5", "test-only", "https://api.anthropic.com",
				Duration.ofSeconds(10)), Duration.ofSeconds(3), USAGE).params(ask);
		assertThat(opus.thinking()).as("other models reject a disabled setting").isEmpty();
	}

	@Test
	void secretsNeverAppearInLogsOrToString() {
		var props = new ModelProperties.Claude("claude-haiku-5-5", "sk-ant-secret-value", "https://api.anthropic.com", Duration.ofSeconds(10));
		assertThat(props.toString()).doesNotContain("sk-ant-secret-value").contains("<set>");
	}
}
