package app.attention.candidates;

import app.attention.FixtureGuild;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces Discord-backed access checks with the fixture guild's permission matrix. */
@TestConfiguration(proxyBeanMethods = false)
class FixtureAccessConfig {

	@Bean
	@Primary
	FixtureGuild fixtureAccess() {
		return new FixtureGuild();
	}
}
