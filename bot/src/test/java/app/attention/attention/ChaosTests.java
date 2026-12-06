package app.attention.attention;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.delivery.Dispatcher;
import app.attention.delivery.DmSender.SendResult;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** M8 chaos: database pause, restart mid-send, lost hand-off, 429 storm. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class ChaosTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired Pipeline pipeline;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;
	@Autowired PostgreSQLContainer postgres;

	long nextId = 60_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
	}

	IncomingMessage msg(String text) {
		return new IncomingMessage(g.guildId, g.channel("incidents"), null, nextId++, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
	}

	@Test
	void databasePauseDelaysButLosesNothing() throws Exception {
		var docker = DockerClientFactory.instance().client();
		docker.pauseContainerCmd(postgres.getContainerId()).exec();
		Thread unpause = Thread.ofVirtual().start(() -> {
			try {
				Thread.sleep(3000);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			docker.unpauseContainerCmd(postgres.getContainerId()).exec();
		});
		long start = System.nanoTime();
		ingest.onCreate(msg(OUTAGE), true);                      // blocks while the database is frozen, then completes
		Duration blocked = Duration.ofNanos(System.nanoTime() - start);
		unpause.join();
		for (int i = 0; i < 5; i++) {
			ingest.onCreate(msg(OUTAGE + " #" + i), true);
		}
		dispatcher.dispatchOnce();
		assertThat(blocked).as("ingestion waited for the database").isGreaterThan(Duration.ofSeconds(2));
		assertThat(count(jdbc, "select count(*) from source_event")).isEqualTo(6);
		assertThat(count(jdbc, "select count(*) from source_event where processed_at is null")).isZero();
		assertThat(dms.sent).as("notifications still go out after recovery").isNotEmpty();
	}

	@Test
	void restartWhileSendingResendsInsteadOfLosing() {
		ingest.onCreate(msg(OUTAGE), true);
		jdbc.sql("update delivery_outbox set status = 'SENDING'").update();   // crashed mid-send
		dispatcher.start();                                                   // what a restart does
		dispatcher.stop();
		dispatcher.dispatchOnce();
		assertThat(dms.sent).hasSize(3);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status <> 'SENT'")).isZero();
	}

	@Test
	void lostHandOffIsPickedUpByTheSweeper() {
		ingest.onCreate(msg(OUTAGE), true);
		// Simulate a lost in-memory hand-off: the message is journaled but nothing decided.
		jdbc.sql("delete from delivery_outbox").update();
		jdbc.sql("delete from decision").update();
		jdbc.sql("update source_event set processed_at = null").update();
		pipeline.sweep();
		assertThat(count(jdbc, "select count(*) from source_event where processed_at is null")).isZero();
		assertThat(count(jdbc, "select count(*) from decision where outcome = 'IMMEDIATE'")).isEqualTo(3);
	}

	@Test
	void rateLimitStormBacksOffInsteadOfSpinning() {
		for (int i = 0; i < 50; i++) {
			dms.willReturn(new SendResult.Retryable("RATE_LIMITED"));
		}
		ingest.onCreate(msg(OUTAGE), true);
		for (int i = 0; i < 10; i++) {
			dispatcher.dispatchOnce();                                         // called repeatedly, like a busy loop would
		}
		long deliveries = count(jdbc, "select count(*) from delivery_outbox");
		assertThat(count(jdbc, "select sum(attempts) from delivery_outbox")).as("one attempt each; the rest wait for backoff").isEqualTo(deliveries);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status = 'PENDING' and next_attempt_at > now()")).isEqualTo(deliveries);
	}
}
