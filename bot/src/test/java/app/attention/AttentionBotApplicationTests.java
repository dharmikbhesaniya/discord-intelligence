package app.attention;

import static org.assertj.core.api.Assertions.assertThat;

import net.dv8tion.jda.api.JDA;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

@SpringBootTest(properties = "attention.discord.enabled=false")
class AttentionBotApplicationTests {

	@Autowired
	ApplicationContext context;

	@Autowired
	HealthEndpoint health;

	@Test
	void startsWithoutDiscordWhenDisabled() {
		assertThat(context.getBeanNamesForType(JDA.class)).isEmpty();
	}

	@Test
	void reportsHealthy() {
		assertThat(health.health().getStatus()).isEqualTo(Status.UP);
	}
}
