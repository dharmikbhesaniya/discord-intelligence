package app.attention.events;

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
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** F16 / acceptance gate 9: limited mode and "Track this". */
@IntegrationTest
@Import(PipelineTestConfig.class)
class TrackThisTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired TrackThisCommand track;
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
	}

	IncomingMessage msg(long id, String channel, String text) {
		return new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
	}

	@Test
	void limitedModeMessageWithoutTextIsNotifiedOnceSomeoneTracksIt_gate9() {
		ingest.onCreate(msg(1, "incidents", ""), true);                        // what the gateway delivers without the intent
		dispatcher.dispatchOnce();
		assertThat(dms.sent).as("no text → no notification").isEmpty();

		assertThat(track.track(msg(1, "incidents", OUTAGE), true)).contains("I'll let members who need this know");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(g.member("p-backend"), g.member("p-devops"));
		assertThat(dms.sent).allSatisfy(s -> assertThat(s.message().text()).contains("Production Redis is down"));
	}

	@Test
	void unseenMessageCanBeTrackedDirectly() {
		assertThat(track.track(msg(2, "incidents", OUTAGE), true)).contains("I'll let members");
		assertThat(count(jdbc, "select count(*) from decision where outcome = 'IMMEDIATE'")).isPositive();
	}

	@Test
	void alreadyTrackedMessageIsNotProcessedTwice() {
		ingest.onCreate(msg(3, "incidents", OUTAGE), true);
		long decisions = count(jdbc, "select count(*) from decision");
		assertThat(track.track(msg(3, "incidents", OUTAGE), true)).startsWith("Already tracked");
		assertThat(count(jdbc, "select count(*) from decision")).isEqualTo(decisions);
	}

	@Test
	void allIngestionChecksStillApply() {
		assertThat(track.track(msg(4, "hr-private", OUTAGE), true)).contains("doesn't read this channel");
		assertThat(track.track(msg(5, "incidents", "   "), true)).contains("no text");
		assertThat(track.track(msg(6, "incidents", OUTAGE), false)).contains("can't see this channel");
		assertThat(count(jdbc, "select count(*) from source_event where message_id in (4, 5, 6)")).isZero();
	}
}
