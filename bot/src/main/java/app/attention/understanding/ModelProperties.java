package app.attention.understanding;

import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Optional AI help (bot blueprint §8.4, M7, P68, P69). The rules always run and always decide who may see what. Two roles:
 * TypeSafe Jev makes the judgment calls the rules are unsure about (the only decision model); Claude or ChatGPT (the
 * "writer") only writes text. Both are used only on servers whose admin turned AI on (V-CFG-05).
 *
 * @param decision               "auto" (default: Jev when TYPESAFE_API_KEY is set), "jev", or "none" (rules decide alone)
 * @param writer                 "auto" (default: Claude when ANTHROPIC_API_KEY is set, else ChatGPT when OPENAI_API_KEY is
 *                               set), "claude", "openai", or "none"
 * @param timeout                hard limit per call (V-AI-04); after it, rules decide
 * @param minRuleConfidence      Jev's second opinion is asked only when rule confidence is below this
 * @param callsPerMinutePerGuild per-server budget for each AI job (V-AI-07)
 * @param closeCallBand          how close to the DM line a member's score must be for Jev to judge it
 * @param dailyLimits            ceilings across all servers, so spend can't grow with traffic
 * @param features               jobs that can be switched off one by one
 * @param governance             summary timeout, each server's share of a daily ceiling, calls at once per AI service (DEV-18)
 */
@Validated
@ConfigurationProperties("attention.model")
public record ModelProperties(@DefaultValue("auto") String decision, @DefaultValue("auto") String writer,
		@DefaultValue("3s") Duration timeout, @DefaultValue("0.7") double minRuleConfidence, @DefaultValue("60") int callsPerMinutePerGuild,
		@DefaultValue("0.05") double closeCallBand, @DefaultValue DailyLimits dailyLimits, @DefaultValue Jev jev,
		@DefaultValue Claude claude, @DefaultValue OpenAi openai, @DefaultValue Features features,
		@DefaultValue Governance governance) {

	/**
	 * @param jev        Jev calls that understand a message (second opinion and meaning match)
	 * @param closeCalls Jev calls about close calls
	 * @param writer     summaries and rule drafts (Claude or ChatGPT)
	 */
	public record DailyLimits(@DefaultValue("3000") int jev, @DefaultValue("1000") int closeCalls, @DefaultValue("300") int writer) {
	}

	/** @param apiKey from TYPESAFE_API_KEY; never logged */
	public record Jev(@DefaultValue("https://api.typesafe.ai") String baseUrl, @DefaultValue("jev-1.16.0") String model, String apiKey) {

		boolean hasKey() {
			return hasText(apiKey);
		}

		@Override
		public String toString() {
			return "Jev[baseUrl=" + baseUrl + ", model=" + model + ", apiKey=" + mask(apiKey) + "]";
		}
	}

	/**
	 * @param apiKey       from ANTHROPIC_API_KEY; never logged
	 * @param draftTimeout "Describe in words" waits longer: the member is waiting for a draft, not a message for a DM
	 */
	public record Claude(@DefaultValue("claude-haiku-5-5") String model, String apiKey,
			@DefaultValue("https://api.anthropic.com") String baseUrl, @DefaultValue("10s") Duration draftTimeout) {

		boolean hasKey() {
			return hasText(apiKey);
		}

		@Override
		public String toString() {
			return "Claude[model=" + model + ", baseUrl=" + baseUrl + ", apiKey=" + mask(apiKey) + "]";
		}
	}

	/**
	 * @param apiKey          from OPENAI_API_KEY; never logged
	 * @param reasoningEffort "none" for gpt-6-luna; models that don't accept "none" need "low"
	 */
	public record OpenAi(@DefaultValue("gpt-6-luna") String model, String apiKey, @DefaultValue("https://api.openai.com") String baseUrl,
			@DefaultValue("none") String reasoningEffort) {

		boolean hasKey() {
			return hasText(apiKey);
		}

		@Override
		public String toString() {
			return "OpenAi[model=" + model + ", baseUrl=" + baseUrl + ", reasoningEffort=" + reasoningEffort + ", apiKey=" + mask(apiKey) + "]";
		}
	}

	/**
	 * @param meaningMatch match messages to members' topics and own kinds by meaning, not only by their words (Jev)
	 * @param closeCalls   let Jev judge members whose score is just under or over the DM line
	 * @param ruleDrafts   turn "Describe in words" into a better draft rule (writer)
	 * @param summaries    one-line summary of long messages in DMs and the digest (writer)
	 */
	public record Features(@DefaultValue("true") boolean meaningMatch, @DefaultValue("true") boolean closeCalls,
			@DefaultValue("true") boolean ruleDrafts, @DefaultValue("true") boolean summaries) {
	}

	/**
	 * DEV-18 (R-AI-19, R-AI-20).
	 *
	 * @param summaryTimeout summaries wait longer than Jev's quick judgments; a writer answer took about 2.8 s in the live check
	 * @param perServerShare the most of any daily ceiling one server may use (0 to 1), so one busy server can't use up the day
	 * @param maxConcurrent  calls at once per AI service; beyond it a call is skipped and the rules decide (nothing waits)
	 */
	public record Governance(@DefaultValue("6s") Duration summaryTimeout, @DefaultValue("0.5") double perServerShare,
			@DefaultValue("4") int maxConcurrent) {
	}

	/** Jev is configured and allowed to make the judgment calls. */
	public boolean decisionsEnabled() {
		return !"none".equals(decision) && jev.hasKey();
	}

	/** "claude", "openai" or "none". */
	public String effectiveWriter() {
		return switch (writer) {
			case "auto" -> claude.hasKey() ? "claude" : openai.hasKey() ? "openai" : "none";
			case "claude" -> claude.hasKey() ? "claude" : "none";
			case "openai" -> openai.hasKey() ? "openai" : "none";
			default -> "none";
		};
	}

	/** Summaries and rule drafts can be written. */
	public boolean writerAvailable() {
		return !"none".equals(effectiveWriter());
	}

	@AssertTrue(message = "attention.model.decision must be auto, jev or none ('jev' needs TYPESAFE_API_KEY); attention.model.writer must be "
			+ "auto, claude, openai or none ('claude' needs ANTHROPIC_API_KEY, 'openai' needs OPENAI_API_KEY); attention.model.governance needs "
			+ "per-server-share above 0 and at most 1, max-concurrent at least 1 and a positive summary-timeout")
	public boolean isConfigurationValid() {
		boolean decisionOk = switch (decision) {
			case "auto", "none" -> true;
			case "jev" -> jev.hasKey();
			default -> false;
		};
		boolean writerOk = switch (writer) {
			case "auto", "none" -> true;
			case "claude" -> claude.hasKey();
			case "openai" -> openai.hasKey();
			default -> false;
		};
		boolean governanceOk = governance.perServerShare() > 0 && governance.perServerShare() <= 1 && governance.maxConcurrent() >= 1
				&& governance.summaryTimeout().isPositive();
		return decisionOk && writerOk && governanceOk;
	}

	private static boolean hasText(String s) {
		return s != null && !s.isBlank();
	}

	private static String mask(String key) {
		return hasText(key) ? "<set>" : "<missing>";
	}
}
