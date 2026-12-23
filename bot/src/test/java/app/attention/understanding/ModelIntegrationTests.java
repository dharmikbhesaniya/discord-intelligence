package app.attention.understanding;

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
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** M7: when the optional model is used, what it sees, and acceptance gate 5 (model outage loses nothing). */
@IntegrationTest
@Import({ PipelineTestConfig.class, ModelIntegrationTests.Config.class })
@TestPropertySource(properties = { "attention.model.jev.api-key=test-only",
		"attention.model.jev.base-url=http://127.0.0.1:9", "attention.model.calls-per-minute-per-guild=1000" })
class ModelIntegrationTests {

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {
		@Bean
		@Primary
		ScriptedModel scriptedModel() {
			return new ScriptedModel();
		}
	}

	static final String UNCLEAR = "the checkout thing is acting weird again";      // no rule cues → OTHER, confidence 0.5
	static final String CLEAR = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired Understanding understanding;
	@Autowired ScriptedModel model;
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

	long nextId = 9_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		model.reset();
		understanding.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
	}

	void allowModel() {
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), true);
	}

	@Test
	void neverCalledUnlessTheAdminTurnedItOn_V_AI_01() {
		EventSignals s = understanding.understand(g.guildId, UNCLEAR, false);
		assertThat(model.calls.get()).isZero();
		assertThat(s.source()).isEqualTo("rules");
	}

	@Test
	void calledOnlyWhenTheRulesAreUnsure() {
		allowModel();
		assertThat(understanding.understand(g.guildId, CLEAR, false).source()).isEqualTo("rules");
		assertThat(model.calls.get()).as("rules were confident").isZero();
		EventSignals s = understanding.understand(g.guildId, UNCLEAR, false);
		assertThat(model.calls.get()).isEqualTo(1);
		assertThat(s.source()).isEqualTo("model:jev-1.14.0");
		assertThat(s.eventType()).isEqualTo("INCIDENT");
		assertThat(s.topics()).as("topics stay rule-based").isEqualTo(understanding.rulesOnly(UNCLEAR, false).topics());
	}

	@Test
	void modelSeesRedactedTextOnly_V_AI_02() {
		allowModel();
		understanding.understand(g.guildId, "<@900000000000000301> the thing is weird, password=hunter2", true);
		assertThat(model.lastText).contains("@member", "[redacted]").doesNotContain("900000000000000301", "hunter2");
	}

	@Test
	void failuresFallBackToRulesAndOpenTheBreaker_F14() {
		allowModel();
		model.mode = ScriptedModel.Mode.FAIL;
		for (int i = 0; i < 25; i++) {
			assertThat(understanding.understand(g.guildId, UNCLEAR, false).source()).isEqualTo("rules");
		}
		assertThat(model.calls.get()).as("breaker stops calling after 10 failures").isEqualTo(10);
		assertThat(understanding.breakerState()).isEqualTo(CircuitBreaker.State.OPEN);
	}

	@Test
	void modelOutageLosesNothingAndStaysFast_acceptance5() {
		allowModel();
		model.mode = ScriptedModel.Mode.SLOW_FAIL;
		long start = System.nanoTime();
		for (int i = 0; i < 30; i++) {
			ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, nextId++, g.member("m-engineer-paused"), false, null,
					false, OffsetDateTime.now(ZoneOffset.UTC), null, "redis " + UNCLEAR + " #" + i, List.of(), List.of(), false, null, 0, 0, 0,
					IncomingMessage.Origin.LIVE), true);
		}
		Duration took = Duration.ofNanos(System.nanoTime() - start);
		assertThat(count(jdbc, "select count(*) from source_event where processed_at is null")).as("nothing left unprocessed").isZero();
		assertThat(count(jdbc, "select count(*) from source_event")).isEqualTo(30);
		assertThat(count(jdbc, "select count(*) from decision where model_version <> 'rules'")).as("all decided by rules").isZero();
		assertThat(count(jdbc, "select count(*) from decision")).as("decisions still made").isPositive();
		assertThat(model.calls.get()).isLessThanOrEqualTo(10);
		assertThat(took).as("slow model bounded by the breaker").isLessThan(Duration.ofSeconds(5));
	}

	@Test
	void decisionsRecordWhichModelWasUsed() {
		allowModel();
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, nextId++, g.member("m-engineer-paused"), false, null,
				false, OffsetDateTime.now(ZoneOffset.UTC), null, "redis " + UNCLEAR, List.of(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE), true);
		assertThat(jdbc.sql("select distinct model_version from decision").query(String.class).list()).containsExactly("model:jev-1.14.0");
	}

	@Test
	void perServerBudgetLimitsCalls_V_AI_07() {
		allowModel();
		// The budget is 1000/min in this context; check the mechanism directly with a small one.
		var props = new ModelProperties("jev", "none", Duration.ofMillis(800), 0.7, 2, 0.05, new ModelProperties.DailyLimits(3000, 1000, 300),
				new ModelProperties.Jev("http://x", "jev-latest", "k"),
				new ModelProperties.Claude("claude-haiku-5-5", null, "https://api.anthropic.com", Duration.ofSeconds(10)),
				new ModelProperties.OpenAi("gpt-6-luna", null, "https://api.openai.com", "none"), new ModelProperties.Features(true, true, true, true), new ModelProperties.Governance(java.time.Duration.ofSeconds(6), 1.0, 4));
		var small = new Understanding(new SignalClassifier(topics()), providerOf(model), props, guilds,
				new ModelGate(props, new io.micrometer.core.instrument.simple.SimpleMeterRegistry()), new AiHealth((DecisionModel) null, null));
		for (int i = 0; i < 5; i++) {
			small.understand(g.guildId, UNCLEAR, false);
		}
		assertThat(model.calls.get()).isEqualTo(2);
	}

	static app.attention.profile.DefaultTopics topics() {
		try {
			var c = app.attention.profile.DefaultTopics.class.getDeclaredConstructor();
			c.setAccessible(true);
			return c.newInstance();
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static org.springframework.beans.factory.ObjectProvider<DecisionModel> providerOf(DecisionModel m) {
		var f = new org.springframework.beans.factory.support.StaticListableBeanFactory();
		f.addBean("model", m);
		return f.getBeanProvider(DecisionModel.class);
	}
}
