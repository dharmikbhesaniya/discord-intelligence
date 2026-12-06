package app.attention.understanding;

import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Optional structured model (bot blueprint §8.4, M7). Off unless {@code provider=jev} AND an admin turns it on
 * for their server (V-CFG-05).
 *
 * @param provider                "rules" (default, no model) or "jev"
 * @param timeout                 hard limit per call (V-AI-04); after it, rules decide
 * @param minRuleConfidence       the model is asked only when rule confidence is below this
 * @param callsPerMinutePerGuild  per-server budget (V-AI-07)
 */
@Validated
@ConfigurationProperties("attention.model")
public record ModelProperties(@DefaultValue("rules") String provider, @DefaultValue("800ms") Duration timeout,
		@DefaultValue("0.7") double minRuleConfidence, @DefaultValue("60") int callsPerMinutePerGuild, @DefaultValue Jev jev) {

	/** @param apiKey from TYPESAFE_API_KEY; never logged */
	public record Jev(@DefaultValue("https://api.typesafe.ai") String baseUrl, @DefaultValue("jev-latest") String model, String apiKey) {

		@Override
		public String toString() {
			return "Jev[baseUrl=" + baseUrl + ", model=" + model + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "<missing>" : "<set>") + "]";
		}
	}

	public boolean enabled() {
		return "jev".equals(provider);
	}

	@AssertTrue(message = "attention.model.provider must be 'rules' or 'jev', and 'jev' needs attention.model.jev.api-key (set TYPESAFE_API_KEY)")
	public boolean isConfigurationValid() {
		return "rules".equals(provider) || ("jev".equals(provider) && jev.apiKey() != null && !jev.apiKey().isBlank());
	}
}
