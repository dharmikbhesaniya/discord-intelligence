package app.attention.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** P69: a decision Jev moved on a close call says so in plain words, and so does a meaning match. */
class CloseCallExplanationTests {

	@Test
	void closeCallsAndMeaningMatchesNameJev() {
		assertThat(Explanations.CODES.get("AI_CLOSE_CALL_UP")).contains("Jev", "attention now");
		assertThat(Explanations.CODES.get("AI_CLOSE_CALL_DOWN")).contains("Jev", "digest");
		assertThat(Explanations.CODES.get("AI_CLOSE_CALL_PENDING")).contains("digest");
	}

	@Test
	void theFooterNamesJevWhenItJudgedARuleBasedDecision() {
		assertThat(Explanations.modelNote("rules")).isEqualTo("rule-based, no AI model");
		assertThat(Explanations.modelNote("rules+jev")).isEqualTo("rule-based, with a judgment by Jev (AI)");
		assertThat(Explanations.modelNote("model:jev-1.16.0")).isEqualTo("AI second opinion: jev-1.16.0");
		assertThat(Explanations.modelNote("model:jev-1.16.0+jev")).isEqualTo("AI second opinion: jev-1.16.0");
	}
}
