package app.attention.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Web dashboard and Discord OAuth2 settings.
 *
 * @param discordClientId     Discord application client id (optional if JDA is enabled; falls back to JDA's self application id)
 * @param discordClientSecret Discord OAuth2 client secret (never log or expose)
 * @param redirectUri         exact OAuth2 callback URL registered in the Discord Developer Portal
 * @param devLoginEnabled     local-only dev login bypass; keep false in production
 * @param sessionTtlHours     lifetime of signed web sessions in hours
 * @param secureCookies       mark cookies Secure (set true behind HTTPS)
 */
@Validated
@ConfigurationProperties("attention.web")
public record WebProperties(
		String discordClientId,
		String discordClientSecret,
		@DefaultValue("http://localhost:8080/oauth2/callback") String redirectUri,
		@DefaultValue("false") boolean devLoginEnabled,
		@DefaultValue("168") int sessionTtlHours,
		@DefaultValue("false") boolean secureCookies) {

	public boolean isOauthConfigured(String resolvedClientId) {
		return resolvedClientId != null && !resolvedClientId.isBlank()
				&& discordClientSecret != null && !discordClientSecret.isBlank();
	}

	@Override
	public String toString() {
		return "WebProperties[discordClientId=" + (discordClientId == null || discordClientId.isBlank() ? "<auto>" : discordClientId)
				+ ", discordClientSecret=" + (discordClientSecret == null || discordClientSecret.isBlank() ? "<missing>" : "<hidden>")
				+ ", redirectUri=" + redirectUri + ", devLoginEnabled=" + devLoginEnabled + ", sessionTtlHours=" + sessionTtlHours + "]";
	}
}
