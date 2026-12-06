package app.attention;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Fixture guild + switchable access + fake DM sender, for end-to-end pipeline tests without Discord. */
@TestConfiguration(proxyBeanMethods = false)
public class PipelineTestConfig {

	@Bean
	FixtureGuild fixtureGuild() {
		return new FixtureGuild();
	}

	@Bean
	@Primary
	SwitchableAccess switchableAccess(FixtureGuild g) {
		return new SwitchableAccess(g);
	}

	@Bean
	@Primary
	FakeDmSender fakeDmSender() {
		return new FakeDmSender();
	}
}
