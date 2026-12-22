package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** DEV-07: the content-encryption key is a secret; nothing the bot prints may contain it. Synthetic keys only. */
class SecurityPropertiesTests {

	static final String KEY = "KioqKioqKioqKioqKioqKioqKioqKioqKioqKioqKio=";

	@Test
	void toStringNeverPrintsTheContentKey_DEV07() {
		assertThat(new SecurityProperties(KEY).toString()).doesNotContain(KEY).contains("<hidden>");
	}

	@Configuration
	@EnableConfigurationProperties(SecurityProperties.class)
	static class Config {
	}

	@Test
	void aBadKeyFailsStartupWithoutPrintingIt_DEV07() {
		String bad = "zebra-not-a-real-key-7731";
		new ApplicationContextRunner().withUserConfiguration(Config.class)
				.withPropertyValues("attention.security.content-key=" + bad)
				.run(ctx -> {
					assertThat(ctx).hasFailed();
					StringBuilder all = new StringBuilder();
					for (Throwable t = ctx.getStartupFailure(); t != null; t = t.getCause()) {
						all.append(t).append('\n');
					}
					assertThat(all.toString()).contains("content-key").doesNotContain(bad);
				});
	}
}
