package app.attention.attention;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
import app.attention.events.JournalReader;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** M5 exit: a real-looking message goes through ingest → understand → candidates → decide → outbox → DM. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class PersonaDemoTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired AttentionEngine engine;
	@Autowired JournalReader journal;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextMessageId = 5_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
	}

	long post(String channel, String author, String text, List<String> mentions) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, mentions.stream().map(g::member).toList(), List.of(), false, null,
				0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	Map<String, String> outcomes(long messageId) {
		return jdbc.sql("""
				select d.user_id, d.outcome from decision d join source_event s using (event_id) where s.message_id = ?""")
				.param(messageId).query((rs, i) -> Map.entry(name(rs.getLong(1)), rs.getString(2))).list().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	String name(long id) {
		return g.members.entrySet().stream().filter(e -> e.getValue() == id).findFirst().orElseThrow().getKey();
	}

	@Test
	void outageReachesEveryoneWhoMustKnowFastAndNobodyElse_M5_exit() {
		long start = System.nanoTime();
		long msg = post("incidents", "m-engineer-paused", OUTAGE, List.of());
		dispatcher.dispatchOnce();

		// Backend and DevOps match redis/the channel; the PM follows "Incidents & outages" and a critical outage
		// bypasses their digest-only mode. The designer can't see #incidents; the moderator has no matching setting.
		assertThat(outcomes(msg)).containsEntry("p-backend", "IMMEDIATE").containsEntry("p-devops", "IMMEDIATE")
				.containsEntry("p-pm", "IMMEDIATE")
				.doesNotContainKeys("p-designer", "p-moderator", "m-guest", "m-engineer-paused");
		assertThat(dms.recipients()).containsExactlyInAnyOrder(g.member("p-backend"), g.member("p-devops"), g.member("p-pm"));
		for (FakeDmSender.Sent s : dms.sent) {
			assertThat(Duration.ofNanos(s.atNanos() - start)).as("ingest → DM handed to Discord").isLessThan(Duration.ofSeconds(2));
			assertThat(s.message().text()).contains("Incidents & outages", "Production Redis is down", "Why you're seeing this");
			assertThat(s.message().jumpUrl()).endsWith("/" + g.channel("incidents") + "/" + msg);
		}
		assertThat(dms.sent.stream().filter(s -> s.userId() == g.member("p-backend")).findFirst().orElseThrow().message().text())
				.contains("topic redis");
	}

	@Test
	void processingTwiceNeverDuplicatesDecisionsOrDms_V_DEC_01_V_DLV_01() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE, List.of());
		var event = journal.find(jdbc.sql("select event_id from source_event where message_id = ?").param(msg)
				.query(java.util.UUID.class).single()).orElseThrow();
		assertThat(engine.process(event)).isZero();
		dispatcher.dispatchOnce();
		dispatcher.dispatchOnce();
		assertThat(count(jdbc, "select count(*) from decision")).isEqualTo(3);
		assertThat(dms.sent).hasSize(3);
	}

	@Test
	void socialChatterIsNeverPushed() {
		long msg = post("random", "p-backend", "lol this meme about kubernetes is too real", List.of());
		dispatcher.dispatchOnce();
		assertThat(outcomes(msg).values()).doesNotContain("IMMEDIATE");
		assertThat(dms.sent).isEmpty();
	}

	@Test
	void alwaysKeywordPushesEvenAQuietMessage() {
		long msg = post("devops", "p-backend", "fyi the sev1 runbook moved to the wiki", List.of());
		dispatcher.dispatchOnce();
		assertThat(outcomes(msg)).containsEntry("p-devops", "IMMEDIATE");
		assertThat(dms.recipients()).containsExactly(g.member("p-devops"));
	}

	@Test
	void secondMessageOfTheSameIncidentDoesNotPushAgainUnlessItEscalates_V_DEC_05() {
		post("incidents", "m-engineer-paused", "Redis latency is degraded on checkout", List.of());
		long follow = post("incidents", "m-engineer-paused", "Redis is still degraded, looking into it", List.of());
		dispatcher.dispatchOnce();
		assertThat(outcomes(follow).get("p-devops")).isNotEqualTo("IMMEDIATE");
	}

	@Test
	void accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07() {
		post("incidents", "m-engineer-paused", OUTAGE, List.of());
		access.revoke(g.member("p-backend"));
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).containsExactlyInAnyOrder(g.member("p-devops"), g.member("p-pm"));
		assertThat(jdbc.sql("select last_error from delivery_outbox where user_id = ?").param(g.member("p-backend")).query(String.class).single())
				.isEqualTo("ACCESS_REVOKED");
	}

	@Test
	void deletedMessageIsNotSent_V_DLV_02() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE, List.of());
		ingest.onDelete(msg);
		dispatcher.dispatchOnce();
		assertThat(dms.sent).isEmpty();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status = 'CANCELLED' and last_error = 'SOURCE_DELETED'")).isEqualTo(3);
	}

	@Test
	void closedDmsAreRememberedAndNotRetried_V_DLV_04() {
		dms.willReturn(new SendResult.DmClosed(), new SendResult.DmClosed(), new SendResult.DmClosed());
		post("incidents", "m-engineer-paused", OUTAGE, List.of());
		dispatcher.dispatchOnce();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status = 'FAILED_DM_CLOSED'")).isEqualTo(3);
		assertThat(enrollments.find(g.guildId, g.member("p-backend")).orElseThrow().dmAvailable()).isFalse();
	}

	@Test
	void transientFailuresRetryWithBackoffThenDeadLetter_V_DLV_07() {
		for (int i = 0; i < 10; i++) {
			dms.willReturn(new SendResult.Retryable("HTTP 500"));
		}
		post("devops", "p-backend", "fyi the sev1 runbook moved", List.of());
		for (int attempt = 1; attempt <= 5; attempt++) {
			jdbc.sql("update delivery_outbox set next_attempt_at = now()").update();
			dispatcher.dispatchOnce();
		}
		assertThat(jdbc.sql("select status from delivery_outbox").query(String.class).single()).isEqualTo("DEAD");
		assertThat(count(jdbc, "select count(*) from dead_letter where stage = 'DELIVERY' and attempts = 5")).isEqualTo(1);
		assertThat(dms.sent).isEmpty();
	}

	@Test
	void onlyOneDmPerMemberWithinFiveSeconds_V_DLV_06() {
		// Two separate incidents (different channels → different clusters, so no cooldown merge).
		post("devops", "p-backend", "fyi the sev1 runbook moved", List.of());
		post("incidents", "p-backend", "sev1: payments API not responding", List.of());
		dispatcher.dispatchOnce();
		// Each member got exactly one DM; p-devops's second item rides along in it instead of a second DM (P59).
		assertThat(dms.recipients()).doesNotHaveDuplicates().contains(g.member("p-devops"));
		assertThat(dms.sent.stream().filter(s -> s.userId() == g.member("p-devops")).findFirst().orElseThrow().message().text())
				.contains("runbook").contains("payments API").contains("Also urgent (1 more)");
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and status = 'SENT'", g.member("p-devops"))).isEqualTo(2);
	}
}
