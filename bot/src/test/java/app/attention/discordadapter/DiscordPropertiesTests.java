package app.attention.discordadapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class DiscordPropertiesTests {

	@Configuration
	@EnableConfigurationProperties(DiscordProperties.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class, ValidationAutoConfiguration.class))
			.withUserConfiguration(Config.class);

	@Test
	void failsFastWhenEnabledWithoutToken() {
		runner.withPropertyValues("attention.discord.enabled=true")
				.run(ctx -> assertThat(ctx).hasFailed()
						.getFailure().rootCause().hasMessageContaining("DISCORD_BOT_TOKEN"));
	}

	@Test
	void blankTokenIsRejected() {
		runner.withPropertyValues("attention.discord.enabled=true", "attention.discord.token=   ")
				.run(ctx -> assertThat(ctx).hasFailed());
	}

	@Test
	void tokenNotNeededWhenDisabled() {
		runner.withPropertyValues("attention.discord.enabled=false")
				.run(ctx -> assertThat(ctx).hasNotFailed());
	}

	@Test
	void toStringNeverPrintsTheToken() {
		assertThat(new DiscordProperties(true, "secret-token", true).toString()).doesNotContain("secret-token");
	}
}
