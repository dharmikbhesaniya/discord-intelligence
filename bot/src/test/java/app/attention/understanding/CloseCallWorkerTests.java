package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.TestData;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** DEV-16 (R-AI-09): close calls are settled on their own workers, so a slow Jev never holds up the next message. */
@IntegrationTest
@Import({ PipelineTestConfig.class, CloseCallWorkerTests.Config.class })
@TestPropertySource(properties = { "attention.model.jev.api-key=test-only", "attention.model.jev.base-url=http://127.0.0.1:9",
		"attention.model.calls-per-minute-per-guild=1000", "attention.pipeline.close-call-threads=1" })
class CloseCallWorkerTests {

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {
		@Bean
		@Primary
		ScriptedModel scriptedJev() {
			return new ScriptedModel();
		}
	}

	@Autowired ScriptedModel jev;
	@Autowired Understanding understanding;
	@Autowired IngestService ingest;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired JdbcClient jdbc;

	long nextId = 9_995_000;

	long post(String channel, String text) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	String decision(long messageId, long userId) {
		return jdbc.sql("""
				select d.outcome || ' ' || array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ?""").params(messageId, userId).query(String.class).optional().orElse("");
	}

	@Test
	void aSlowJevDoesntHoldUpOtherMessages_DEV16() throws Exception {
		TestData.clean(jdbc);
		optedInCache.clear();
		jev.reset();
		understanding.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), true);
		long designer = g.member("p-designer");
		jev.answer = new DecisionModel.ModelSignals("DEADLINE", 0.8, 0.0, 0.9, "jev-1.16.0");
		jdbc.sql("update member_enrollment set delivery_mode = 'IMMEDIATE' where user_id = ?").param(designer).update();
		optedInCache.clear();
		jev.nowYes.put(AiHelpTests.DESIGN_LABEL, 0.9);
		CountDownLatch release = new CountDownLatch(1);
		jev.onCloseCall = () -> {
			try {
				release.await(10, TimeUnit.SECONDS);                                  // Jev is slow
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		};

		long started = System.nanoTime();
		long held = post("general", AiHelpTests.DESIGN_UNCLEAR);
		long outage = post("incidents", "Production Redis is down, checkout API returning 500 errors for everyone");
		Duration took = Duration.ofNanos(System.nanoTime() - started);

		assertThat(took).as("posting didn't wait for Jev").isLessThan(Duration.ofSeconds(3));
		assertThat(decision(held, designer)).as("still being judged").contains("AI_CLOSE_CALL_PENDING");
		assertThat(decision(outage, g.member("p-backend"))).as("the outage was decided at once").startsWith("IMMEDIATE");

		release.countDown();
		long deadline = System.currentTimeMillis() + 10_000;
		while (decision(held, designer).contains("AI_CLOSE_CALL_PENDING") && System.currentTimeMillis() < deadline) {
			Thread.sleep(50);
		}
		assertThat(decision(held, designer)).as("settled once Jev answered").startsWith("IMMEDIATE").contains("AI_CLOSE_CALL_UP");
	}
}
