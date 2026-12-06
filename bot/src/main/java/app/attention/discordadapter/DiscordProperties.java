package app.attention.discordadapter;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Discord connection settings (V-OPS-03: validated at boot).
 *
 * @param enabled connect to Discord; false only for tests and local runs without a token
 * @param token   bot token, from the DISCORD_BOT_TOKEN environment variable; never commit it
 * @param messageContentIntent request the privileged Message Content intent. false = limited mode (F16): only messages
 *                that mention the bot or are shared with "Track this" carry text
 */
@Validated
@ConfigurationProperties("attention.discord")
public record DiscordProperties(@DefaultValue("true") boolean enabled, String token, @DefaultValue("true") boolean messageContentIntent) {

	@AssertTrue(message = "attention.discord.token is required when attention.discord.enabled=true (set DISCORD_BOT_TOKEN)")
	public boolean isTokenPresentWhenEnabled() {
		return !enabled || (token != null && !token.isBlank());
	}

	@Override
	public String toString() {
		return "DiscordProperties[enabled=" + enabled + ", token=" + (token == null || token.isBlank() ? "<missing>" : "<set>") + "]";
	}
}
