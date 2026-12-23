package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import app.attention.IntegrationTest;
import app.attention.TestData;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** DEV-18 (R-AI-19): the daily AI ceilings are kept in the database, so a restart doesn't hand out a fresh day's budget. */
@IntegrationTest
class DailyUsageTests {

	@Autowired JdbcClient jdbc;
	@Autowired ModelDailyUsageRepository usageRepo;

	ModelGate freshGate(int writerLimit) {
		var props = new ModelProperties("auto", "auto", Duration.ofSeconds(3), 0.7, 1000, 0.05,
				new ModelProperties.DailyLimits(100, 100, writerLimit), new ModelProperties.Jev("u", "jev-1.16.0", ""),
				new ModelProperties.Claude("claude-haiku-5-5", "", "u", Duration.ofSeconds(10)), new ModelProperties.OpenAi("gpt-6-luna", "", "u", "none"),
				new ModelProperties.Features(true, true, true, true), new ModelProperties.Governance(Duration.ofSeconds(6), 1.0, 4));
		return new ModelGate(props, new SimpleMeterRegistry(), new DailyUsage(usageRepo));
	}

	@Test
	void aRestartKeepsTheDaysCount_DEV18() {
		TestData.clean(jdbc);
		assertThat(freshGate(1).call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "first")).isPresent();
		ModelGate afterRestart = freshGate(1);
		assertThat(afterRestart.call(2, "summary", "claude", ModelGate.Quota.WRITER, () -> "second")).as("same UTC day, new process").isEmpty();
		assertThat(jdbc.sql("select sum(used) from model_daily_usage where quota = 'WRITER' and guild_id = 0").query(Long.class).single())
				.isEqualTo(1);
	}
}
