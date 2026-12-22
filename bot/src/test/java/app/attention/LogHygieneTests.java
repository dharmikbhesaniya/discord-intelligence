package app.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import app.attention.delivery.Dispatcher;
import app.attention.delivery.DmSender.SendResult;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** V-PRIV-01 / blueprint §12: with DEBUG logging, a full message lifecycle never logs message text or secrets. */
@IntegrationTest
@Import(PipelineTestConfig.class)
@TestPropertySource(properties = { "logging.level.app.attention=DEBUG" })
@ExtendWith(OutputCaptureExtension.class)
class LogHygieneTests {

	static final String MARKER = "zebra-quartz-7731 redis is down";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	@Test
	void logsNeverContainMessageTextOrKeys(CapturedOutput output) {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		dms.willReturn(new SendResult.Retryable("HTTP 500"));
		long id = 80_000_000;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, MARKER + " — 500 errors outage", List.of(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE), true);
		ingest.onEdit(new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC), MARKER + " (edited)", List.of(), List.of(), false, null,
				0, 0, 0, IncomingMessage.Origin.LIVE), true);
		dispatcher.dispatchOnce();
		ingest.onDelete(id);

		assertThat(dms.sent).as("the flow really ran").isNotEmpty();
		assertThat(output.getAll()).doesNotContain("zebra-quartz-7731", IntegrationTest.TEST_CONTENT_KEY);
	}

	@org.springframework.beans.factory.annotation.Autowired org.springframework.core.env.Environment env;

	/** DEV-07: endpoints that can dump configuration (and so secrets) are never exposed. */
	@Test
	void noEndpointThatCouldPrintSecretsIsExposed_DEV07() {
		String exposed = env.getProperty("management.endpoints.web.exposure.include", "");
		assertThat(java.util.List.of(exposed.split("\\s*,\\s*"))).containsExactlyInAnyOrder("health", "info", "prometheus")
				.doesNotContain("env", "configprops", "heapdump", "threaddump", "loggers", "*");
	}
}
