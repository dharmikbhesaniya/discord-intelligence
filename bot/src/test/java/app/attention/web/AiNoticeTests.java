package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** P69: the web dashboard's AI notice names only the models this bot uses, so admins know whose terms to check. */
class AiNoticeTests {

	@Test
	void theDashboardNoticeNamesOnlyTheModelsThisBotUses() {
		assertThat(AdminDashboardService.notice(true, "ChatGPT (OpenAI)")).contains("TypeSafe Jev", "ChatGPT (OpenAI)", "Never sent")
				.doesNotContain("Claude");
		assertThat(AdminDashboardService.notice(false, "Claude (Anthropic)")).contains("Claude (Anthropic)").doesNotContain("Jev", "ChatGPT");
	}
}
