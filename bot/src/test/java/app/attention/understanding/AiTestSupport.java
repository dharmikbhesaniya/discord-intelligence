package app.attention.understanding;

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
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import app.attention.rules.RuleDraftService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/**
 * P68, P69: Jev makes the judgment calls (second opinion, matching by meaning, close calls); the writer (Claude or
 * ChatGPT) writes rule drafts and summaries; the rules stay in charge. Both are scripted; nothing leaves the machine.
 */

/** Shared setup for the AI help tests: scripted models, the fixture server, and posting helpers. */
@IntegrationTest
@Import({ PipelineTestConfig.class, AiTestSupport.Config.class })
@TestPropertySource(properties = { "attention.model.jev.api-key=test-only", "attention.model.jev.base-url=http://127.0.0.1:9",
		"attention.model.claude.api-key=test-only", "attention.model.claude.base-url=http://127.0.0.1:9",
		"attention.model.calls-per-minute-per-guild=1000" })
abstract class AiTestSupport {

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {
		@Bean
		@Primary
		ScriptedWriter scriptedWriter() {
			return new ScriptedWriter();
		}

		@Bean
		@Primary
		ScriptedModel scriptedJev() {
			return new ScriptedModel();
		}
	}

	static final String UNCLEAR = "the checkout thing is acting weird again";
	static final String COMPLAINT = "Two big accounts wrote in today, they are furious about the new pricing page and want to cancel";
	static final String LONG_OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone. It started at 14:02 UTC "
			+ "right after the config push; payments and signups are failing, the status page is updated and the on-call team is rolling "
			+ "back now. Please hold all deploys until we confirm recovery.";

	@Autowired Understanding understanding;
	@Autowired AiAssist assist;
	@Autowired ScriptedWriter writer;
	@Autowired ScriptedModel jev;
	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired RuleDraftService ruleDrafts;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_900_000;

	@BeforeEach
	void setUp() {
		TestData.reset(jdbc, optedInCache, access, dms, dispatcher);
		writer.reset();
		jev.reset();
		understanding.reset();
		assist.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		optedInCache.clear();
	}

	void allowAi() {
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), true);
	}

	long post(String channel, String text) {
		return post(channel, text, IncomingMessage.Origin.LIVE);
	}

	long post(String channel, String text, IncomingMessage.Origin origin) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, origin), true);
		return id;
	}

	String reasons(long messageId, long userId) {
		return jdbc.sql("""
				select array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ?""").params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String outcome(long messageId, long userId) {
		return jdbc.sql("select d.outcome from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?")
				.params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String modelVersion(long messageId, long userId) {
		return jdbc.sql("select d.model_version from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?")
				.params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String dmTo(long userId) {
		return dms.sent.stream().filter(s -> s.userId() == userId).findFirst().orElseThrow().message().text();
	}

	@Autowired app.attention.attention.DecisionQueries decisionQueries;
	@Autowired AiHealth aiHealth;

	@Autowired org.springframework.context.ApplicationEventPublisher events;

	void summaryAnswer() {
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, checkout failing, rollback in progress.\"}");
	}
}
