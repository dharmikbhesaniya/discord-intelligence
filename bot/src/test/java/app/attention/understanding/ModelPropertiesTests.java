package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/** P69: who decides (Jev only) and who writes (Claude or ChatGPT), from the keys and the two role settings. */
class ModelPropertiesTests {

	static ModelProperties props(String decision, String writer, String jevKey, String claudeKey, String openAiKey) {
		return new ModelProperties(decision, writer, Duration.ofSeconds(3), 0.7, 60, 0.05, new ModelProperties.DailyLimits(3000, 1000, 300),
				new ModelProperties.Jev("https://api.typesafe.ai", "jev-1.16.0", jevKey),
				new ModelProperties.Claude("claude-haiku-5-5", claudeKey, "https://api.anthropic.com", Duration.ofSeconds(10)),
				new ModelProperties.OpenAi("gpt-6-luna", openAiKey, "https://api.openai.com", "none"),
				new ModelProperties.Features(true, true, true, true), new ModelProperties.Governance(java.time.Duration.ofSeconds(6), 1.0, 4));
	}

	@Test
	void onlyJevMakesDecisionsAndTheWriterNeverStandsIn() {
		ModelProperties claudeOnly = props("auto", "auto", "", "sk-ant", "");
		assertThat(claudeOnly.decisionsEnabled()).isFalse();
		assertThat(claudeOnly.effectiveWriter()).isEqualTo("claude");
		assertThat(claudeOnly.isConfigurationValid()).isTrue();

		ModelProperties jevAndOpenAi = props("auto", "auto", "ts-key", "", "sk-openai");
		assertThat(jevAndOpenAi.decisionsEnabled()).isTrue();
		assertThat(jevAndOpenAi.effectiveWriter()).isEqualTo("openai");
	}

	@Test
	void claudeIsTheDefaultWriterWhenBothKeysAreSet() {
		assertThat(props("auto", "auto", "", "sk-ant", "sk-openai").effectiveWriter()).isEqualTo("claude");
		assertThat(props("auto", "openai", "", "sk-ant", "sk-openai").effectiveWriter()).isEqualTo("openai");
		assertThat(props("auto", "auto", "", "", "").writerAvailable()).isFalse();
		assertThat(props("auto", "none", "", "sk-ant", "").writerAvailable()).isFalse();
	}

	@Test
	void decisionNoneTurnsJevOffEvenWithAKey() {
		assertThat(props("none", "auto", "ts-key", "", "").decisionsEnabled()).isFalse();
		assertThat(props("jev", "auto", "ts-key", "", "").decisionsEnabled()).isTrue();
	}

	@Test
	void aChosenModelWithoutItsKeyOrAnUnknownValueIsInvalid() {
		assertThat(props("auto", "openai", "", "sk-ant", "").isConfigurationValid()).isFalse();
		assertThat(props("auto", "claude", "", "", "sk-openai").isConfigurationValid()).isFalse();
		assertThat(props("jev", "auto", "", "", "").isConfigurationValid()).isFalse();
		assertThat(props("claude", "auto", "ts-key", "sk-ant", "").isConfigurationValid()).as("the writer can't decide").isFalse();
		assertThat(props("auto", "gemini", "", "", "").isConfigurationValid()).isFalse();
	}

	@Test
	void keysNeverAppearInToString() {
		String s = props("auto", "auto", "ts-secret", "sk-ant-secret", "sk-openai-secret").toString();
		assertThat(s).doesNotContain("ts-secret", "sk-ant-secret", "sk-openai-secret").contains("<set>");
	}
}
