package app.attention;

import static org.assertj.core.api.Assertions.assertThat;

import net.dv8tion.jda.api.JDA;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class AttentionBotApplicationTests {

	@Autowired
	ApplicationContext context;

	@Autowired
	HealthEndpoint health;

	@Autowired
	JdbcClient jdbc;

	@Test
	void startsWithoutDiscordWhenDisabled() {
		assertThat(context.getBeanNamesForType(JDA.class)).isEmpty();
	}

	@Test
	void reportsHealthyIncludingDatabase() {
		assertThat(health.health().getStatus()).isEqualTo(Status.UP);
	}

	@Test
	void migrationCreatedTheM2Tables() {
		assertThat(jdbc.sql("select table_name from information_schema.tables where table_schema = 'public'")
				.query(String.class).list())
				.contains("guild", "guild_policy", "guild_channel_policy", "member_enrollment", "attention_rule", "audit_log");
	}
}
