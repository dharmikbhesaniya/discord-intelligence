package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.delivery.Dispatcher;
import app.attention.enrollment.Enrollment;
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

/**
 * DEV-19 (R-DEL-01…03): a critical outage that matches more than 200 members. Before DEV-19, everyone past the strongest
 * 200 got it in their inbox only; now they are decided the same way and their DMs go out in later batches.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class FanOutBatchTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final long BASE = 990_000_000_000_000_000L;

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

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		g.members.values().forEach(access::revoke);                         // only the synthetic members below can see it
		access.allowUnknownMembers = true;
		optedInCache.clear();
	}

	@Test
	void membersPastTheFirst200GetTheAlertInALaterBatchNotOnlyInTheInbox_DEV19() {
		for (int i = 0; i < 250; i++) {
			enrollments.optIn(g.guildId, BASE + i, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		}
		long muted = BASE + 248, blocked = BASE + 249;
		profiles.setTopics(g.guildId, muted, Set.of(), Set.of("redis"));
		access.revoke(blocked);
		optedInCache.clear();

		long id = 9_900_000;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, OUTAGE, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);

		String decisions = "from decision d join source_event s using (event_id) where s.message_id = " + id;
		assertThat(jdbc.sql("select count(*) " + decisions + " and d.outcome = 'IMMEDIATE'").query(Long.class).single())
				.as("all 248 eligible members get a DM decision").isEqualTo(248);
		assertThat(jdbc.sql("select count(*) " + decisions).query(Long.class).single()).isEqualTo(248);
		assertThat(jdbc.sql("select count(*) " + decisions + " and 'CANDIDATE_OVERFLOW' = any(d.reason_codes)").query(Long.class).single())
				.as("nobody is moved to the inbox only because of rank").isZero();
		assertThat(jdbc.sql("select count(*) " + decisions + " and d.user_id in (?, ?)").params(muted, blocked).query(Long.class).single())
				.as("muted and blocked members are never decided").isZero();
		assertThat(jdbc.sql("select min(d.user_id) - ?, max(d.user_id) - ?, count(*) " + decisions + " and 'CANDIDATE_BATCH:2' = any(d.reason_codes)")
				.params(BASE, BASE).query((rs, n) -> List.of(rs.getLong(1), rs.getLong(2), rs.getLong(3))).single())
				.as("members 201–248 are in the second batch").containsExactly(200L, 247L, 48L);

		String outbox = "from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id) where s.message_id = " + id;
		assertThat(jdbc.sql("select count(*) " + outbox + " and o.next_attempt_at <= now() + interval '5 seconds'").query(Long.class).single())
				.as("the first batch is ready now").isEqualTo(200);
		assertThat(jdbc.sql("select count(*) " + outbox + " and o.next_attempt_at between now() + interval '50 seconds' and now() + interval '70 seconds'"
				+ " and 'CANDIDATE_BATCH:2' = any(d.reason_codes)").query(Long.class).single())
				.as("the second batch waits about a minute").isEqualTo(48);
	}
}
