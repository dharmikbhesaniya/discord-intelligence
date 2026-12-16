package app.attention.attention;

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
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * P64, the QA/prod case: the PM follows incidents but can't open #devops. Without sharing they never hear about it; when
 * an admin shares #devops's urgent alerts with the pm role, they get a summary — no text, no link — and nothing else.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class AlertSharingTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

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

	long nextMessageId = 9_800_000;
	long pm;
	long pmRole;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		optedInCache.clear();
		pm = g.member("p-pm");
		pmRole = g.roles.get("pm");
		assertThat(g.canView(pm, g.channel("devops"))).as("fixture: the PM can't open #devops").isFalse();
	}

	long post(String channel, String text) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	long decisionsFor(long messageId, long userId) {
		return count(jdbc, "select count(*) from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?",
				messageId, userId);
	}

	@Autowired io.micrometer.core.instrument.MeterRegistry meters;

	@Test
	void withoutSharingNoAccessMeansNoAlert() {
		double blockedBefore = meters.counter("attention.candidates.no_access").count();
		long msg = post("devops", OUTAGE);
		assertThat(decisionsFor(msg, pm)).isZero();
		assertThat(meters.counter("attention.candidates.no_access").count()).as("the PM matched but was blocked by permissions")
				.isGreaterThan(blockedBefore);
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(pm).contains(g.member("p-devops"));
	}

	@Test
	void sharedUrgentAlertArrivesAsASummaryWithoutTextOrLink() {
		guilds.addShare(g.guildId, 1, g.channel("devops"), pmRole);
		long msg = post("devops", OUTAGE);
		assertThat(jdbc.sql("""
				select array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ?""").params(msg, pm).query(String.class).single())
				.contains("SHARED_ALERT:" + pmRole, "EVENT_TYPE:INCIDENT");
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and kind = 'SHARED'", pm)).isEqualTo(1);

		dispatcher.dispatchOnce();
		var dm = dms.sent.stream().filter(s -> s.userId() == pm).findFirst().orElseThrow().message();
		assertThat(dm.text()).contains("Incidents & outages", "reported in", "only a summary is shown")
				.doesNotContain("Redis is down", "checkout API returning");
		assertThat(dm.jumpUrl()).as("no link into a channel they can't open").isNull();
		var engineerDm = dms.sent.stream().filter(s -> s.userId() == g.member("p-devops")).findFirst().orElseThrow().message();
		assertThat(engineerDm.text()).as("members with access still get the full DM").contains("Redis is down");
	}

	@Test
	void onlyUrgentAlertsAreSharedNothingGoesToInboxOrDigest() {
		guilds.addShare(g.guildId, 1, g.channel("devops"), pmRole);
		long calm = post("devops", "we decided to move the deploy freeze to next Friday, release notes are in the doc");
		assertThat(decisionsFor(calm, pm)).isZero();
	}

	@Test
	void sharingStopsWhenTheAdminRemovesItBeforeTheDmLeaves() {
		guilds.addShare(g.guildId, 1, g.channel("devops"), pmRole);
		post("devops", OUTAGE);
		guilds.removeShare(g.guildId, 1, g.channel("devops"), pmRole);
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(pm);
		assertThat(jdbc.sql("select last_error from delivery_outbox where user_id = ? and kind = 'SHARED'").param(pm)
				.query(String.class).single()).isEqualTo("SHARE_REVOKED");
	}

	@Test
	void otherRolesAndChannelsAreUnaffected() {
		guilds.addShare(g.guildId, 1, g.channel("devops"), g.roles.get("moderator"));
		long msg = post("devops", OUTAGE);
		assertThat(decisionsFor(msg, pm)).as("share is for a different role").isZero();
	}
}
