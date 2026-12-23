package app.attention.inbox;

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
 * DEV-26: a member's follow-ups (requests that @mention them, stated deadlines, action items) and timelines of the incidents
 * they were alerted about. Only facts as written in messages they can open; nothing guessed, nothing done on their behalf.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class FollowUpTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String FIXED = "Update: Redis is back up, error rate back to normal";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired FollowUpService followUps;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_400_000;
	long backend, devops;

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
		backend = g.member("p-backend");
		devops = g.member("p-devops");
	}

	long post(String channel, String text, long... mentioned) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, java.util.Arrays.stream(mentioned).boxed().toList(), List.of(), false, null,
				0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	List<FollowUpService.FollowUp> open(long user) {
		return followUps.followUps(user, guildId -> true, false).items();
	}

	FollowUpService.FollowUp about(long user, long messageId) {
		return followUps.followUps(user, guildId -> true, true).items().stream().filter(f -> f.message().messageId() == messageId)
				.findFirst().orElseThrow(() -> new AssertionError("no follow-up for message " + messageId));
	}

	@Test
	void aRequestThatMentionsYouWithADeadlineIsAFollowUp_DEV26() {
		long id = post("backend", "<@" + backend + "> can you review the payments PR by Friday 5pm IST?", backend);
		FollowUpService.FollowUp f = about(backend, id);
		assertThat(f.kinds()).contains("ASKS_YOU", "DEADLINE");
		assertThat(f.evidence()).anySatisfy(e -> assertThat(e).contains("you were @mentioned"))
				.anySatisfy(e -> assertThat(e).contains("Deadline (as written): Friday 5pm IST"));
		assertThat(f.state()).isEqualTo("OPEN");
		assertThat(f.message().jumpUrl()).contains(String.valueOf(id));
	}

	/** FUT-03: an action item nobody is named for stays unassigned; the bot never fills in an owner. */
	@Test
	void anUnassignedActionItemStaysUnassigned_DEV26() {
		long id = post("backend", "Action item: update the redis runbook before the next deploy", backend);
		FollowUpService.FollowUp f = about(backend, id);
		assertThat(f.kinds()).contains("ACTION");
		assertThat(f.evidence()).anySatisfy(e -> assertThat(e).contains("Action (as written): update the redis runbook"))
				.anySatisfy(e -> assertThat(e).contains("no owner stated"));
	}

	@Test
	void doneDismissAndReopenAreTheMembersOwn_DEV26() {
		long id = post("backend", "<@" + backend + "> <@" + devops + "> please check the redis alerts by tomorrow", backend, devops);
		followUps.setState(backend, g.guildId, id, "DONE");
		assertThat(open(backend)).extracting(f -> f.message().messageId()).doesNotContain(id);
		assertThat(about(backend, id).state()).isEqualTo("DONE");
		assertThat(about(devops, id).state()).as("only for the member who marked it").isEqualTo("OPEN");
		followUps.setState(backend, g.guildId, id, "DISMISSED");
		assertThat(about(backend, id).state()).isEqualTo("DISMISSED");
		followUps.setState(backend, g.guildId, id, "OPEN");
		assertThat(open(backend)).extracting(f -> f.message().messageId()).contains(id);
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> followUps.setState(backend, g.guildId, 123456L, "DONE"))
				.as("only messages that are one of the member's follow-ups").isInstanceOf(app.attention.discordadapter.UserError.class);
	}

	@Test
	void deletedOrHiddenMessagesDropOut_DEV26() {
		long deleted = post("backend", "<@" + backend + "> can you review the payments PR by Friday?", backend);
		long kept = post("backend", "<@" + backend + "> can you update the deploy checklist by Monday?", backend);
		ingest.onDelete(deleted);
		assertThat(open(backend)).extracting(f -> f.message().messageId()).contains(kept).doesNotContain(deleted);
		access.revoke(backend);
		assertThat(open(backend)).as("lost access: nothing shown").isEmpty();
	}

	@Test
	void aCancellationIsShownAsWritten_DEV26() {
		long id = post("backend", "<@" + backend + "> the review meeting on Friday 3pm is cancelled", backend);
		assertThat(about(backend, id).evidence()).anySatisfy(e -> assertThat(e).contains("Cancelled (as written)"));
	}

	/** An incident the member was alerted about, as a timeline of the messages they can open: reported, then fixed. */
	@Test
	void anIncidentTimelineShowsReportAndFix_DEV26() {
		long report = post("incidents", OUTAGE);
		dispatcher.dispatchOnce();
		long fix = post("incidents", FIXED);
		List<FollowUpService.Timeline> timelines = followUps.followUps(backend, guildId -> true, false).incidents();
		assertThat(timelines).singleElement().satisfies(t -> {
			assertThat(t.state()).isEqualTo("RESOLVED");
			assertThat(t.entries()).extracting(FollowUpService.Entry::label).containsExactly("reported", "fixed");
			assertThat(t.entries()).extracting(e -> e.message().messageId()).containsExactly(report, fix);
		});
		assertThat(followUps.followUps(g.member("p-designer"), guildId -> true, false).incidents()).as("not alerted: no timeline").isEmpty();
	}

	@Test
	void forgetClearsTheMembersFollowUpChoices_DEV26() {
		long id = post("backend", "<@" + backend + "> can you review the payments PR by Friday?", backend);
		followUps.setState(backend, g.guildId, id, "DONE");
		enrollments.forget(g.guildId, backend);
		assertThat(jdbc.sql("select count(*) from follow_up_state where user_id = ?").param(backend).query(Long.class).single()).isZero();
	}
}
