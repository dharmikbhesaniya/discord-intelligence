package app.attention.delivery;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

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

/** P59: during an incident storm a member's queued urgent DMs leave as one combined DM instead of one every 5 s. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class CombinedDmTests {

	static final String FIRST = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String SECOND = "sev1: payments API not responding, all requests timing out";
	static final String THIRD = "URGENT: postgres primary is down, orders API failing for all customers";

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

	long nextMessageId = 7_000_000;
	long backend;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		backend = g.member("p-backend");
	}

	long post(String channel, String text) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	/** Lets the 5-second per-member gap pass without sleeping. */
	void gapPasses() {
		dispatcher.clearRateLimits();
		jdbc.sql("update delivery_outbox set next_attempt_at = now() where status = 'PENDING'").update();
	}

	List<FakeDmSender.Sent> dmsTo(long userId) {
		return dms.sent.stream().filter(s -> s.userId() == userId).toList();
	}

	@Test
	void queuedUrgentDmsLeaveAsOneCombinedDm() {
		post("incidents", FIRST);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).hasSize(1);

		post("backend", SECOND);
		post("devops", THIRD);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("still inside the 5-second gap").hasSize(1);

		gapPasses();
		dispatcher.dispatchOnce();
		List<FakeDmSender.Sent> got = dmsTo(backend);
		assertThat(got).as("one combined DM, not two").hasSize(2);
		String combined = got.get(1).message().text();
		assertThat(combined).contains("payments API").contains("postgres primary").contains("Also urgent (1 more)");
		assertThat(combined.length()).isLessThanOrEqualTo(2000);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and status <> 'SENT'", backend)).isZero();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and combined_into is not null", backend)).isEqualTo(1);
	}

	@Test
	void itemsQueuedTogetherAreCombinedRightAway() {
		post("backend", SECOND);
		post("devops", THIRD);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).hasSize(1);
		assertThat(dmsTo(backend).getFirst().message().text()).contains("payments API").contains("postgres primary");
	}

	@Test
	void aCompanionDeletedBeforeSendingIsLeftOut() {
		post("incidents", FIRST);
		dispatcher.dispatchOnce();
		post("backend", SECOND);
		long deleted = post("devops", THIRD);
		ingest.onDelete(deleted);

		gapPasses();
		dispatcher.dispatchOnce();
		String text = dmsTo(backend).getLast().message().text();
		assertThat(text).contains("payments API").doesNotContain("postgres primary").doesNotContain("Also urgent");
		assertThat(count(jdbc, """
				select count(*) from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
				where o.user_id = ? and s.message_id = ? and o.status = 'CANCELLED'""", backend, deleted)).isEqualTo(1);
	}

	@Test
	void aFailedSendPutsTheCompanionsBackInTheQueue() {
		post("backend", SECOND);
		post("devops", THIRD);
		for (int i = 0; i < 10; i++) {                                        // every recipient's send fails once
			dms.willReturn(new SendResult.Retryable("HTTP_500"));
		}
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).isEmpty();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and status = 'PENDING'", backend)).isEqualTo(2);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where combined_into is not null")).isZero();

		dms.reset();
		gapPasses();
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).hasSize(1);
		assertThat(dmsTo(backend).getFirst().message().text()).contains("payments API").contains("postgres primary");
	}

	@Test
	void combinedTextStaysWithinDiscordsLimit() {
		String longText = "x".repeat(4000);
		String main = DmComposer.compose("INCIDENT", "Server", 1, null, longText, List.of("TOPIC:redis"));
		List<DmComposer.Item> items = java.util.stream.IntStream.range(0, Dispatcher.MAX_COMBINED)
				.mapToObj(i -> new DmComposer.Item("INCIDENT", 1, null, longText, "https://discord.com/channels/1/2/3", false)).toList();
		assertThat(DmComposer.combine(main, items).text().length()).isLessThanOrEqualTo(2000);
	}

	/** DEV-20 (R-DEL-05, R-DEL-06): a many-line alert plus queued ones: every DM fits Discord's limit and nothing queued is lost. */
	@Test
	void manyLineAlertsStillGoOutAndNothingQueuedIsLost_DEV20() {
		post("incidents", FIRST + "\n" + ".\n".repeat(80));
		post("backend", SECOND);
		post("devops", THIRD);
		for (int round = 0; round < 4; round++) {
			gapPasses();
			dispatcher.dispatchOnce();
		}
		List<FakeDmSender.Sent> got = dmsTo(backend);
		assertThat(got).isNotEmpty().allSatisfy(s -> assertThat(s.message().text().length()).isLessThanOrEqualTo(2000));
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and status <> 'SENT'", backend)).as("nothing lost").isZero();
		String all = String.join("\n", got.stream().map(s -> s.message().text()).toList());
		assertThat(all).contains("Production Redis is down", "payments API", "postgres primary");
	}
}
