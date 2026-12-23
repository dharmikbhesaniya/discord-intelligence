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
import app.attention.inbox.InboxService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** DEV-21 (R-DEL-10…15): create, edit, delete and replays end to end, through the pipeline and the dispatcher. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class MessageLifecycleTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired IngestService ingest;
	@Autowired Pipeline pipeline;
	@Autowired Dispatcher dispatcher;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired InboxService inbox;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_700_000;
	long backend;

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
	}

	IncomingMessage msg(long id, String text, OffsetDateTime editedAt, boolean everyone) {
		return new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(5), editedAt, text, List.of(), List.of(), everyone, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE);
	}

	long decisionsFor(long messageId) {
		return count(jdbc, "select count(*) from decision d join source_event s using (event_id) where s.message_id = ?", messageId);
	}

	/**
	 * R-DEL-14: a message journaled while nobody had opted in has no text. When the sweeper later picks it up (after members
	 * opted in), nothing is decided about it as if it had text; it is marked processed, so it isn't picked up again.
	 */
	@Test
	void aMessageJournaledWithoutTextIsNeverDecidedLater_DEV21() {
		List<Long> members = jdbc.sql("select user_id from member_enrollment where guild_id = ? and status = 'OPTED_IN'")
				.param(g.guildId).query(Long.class).list();
		members.forEach(u -> enrollments.pause(g.guildId, u));
		long id = nextId++;
		assertThat(String.valueOf(ingest.onCreate(msg(id, OUTAGE + " @everyone", null, true), true))).isEqualTo("METADATA_ONLY");
		members.forEach(u -> enrollments.resume(g.guildId, u));
		optedInCache.clear();

		pipeline.sweep();

		assertThat(decisionsFor(id)).as("no decision about text the bot never had").isZero();
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ? and processed_at is null", id))
				.as("marked processed, not swept again").isZero();
		long next = nextId++;
		ingest.onCreate(msg(next, OUTAGE, null, false), true);
		assertThat(decisionsFor(next)).as("new messages are handled normally").isPositive();
	}

	/** R-DEL-11: an alert edited to something calm before it was sent: the old text never goes out. */
	@Test
	void anAlertEditedToSomethingCalmBeforeSendingIsNotSent_DEV21() {
		long id = nextId++;
		ingest.onCreate(msg(id, OUTAGE, null, false), true);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status = 'PENDING'")).isPositive();
		ingest.onEdit(msg(id, "Sorry, wrong channel, please ignore", OffsetDateTime.now(ZoneOffset.UTC), false), true);
		dispatcher.dispatchOnce();
		assertThat(dms.sent).as("nothing about the old outage text").noneSatisfy(s -> assertThat(s.message().text()).contains("Redis"));
	}

	/** R-DEL-13: an older edit arriving after a newer one changes nothing; the DM has the newest text. */
	@Test
	void anOlderEditArrivingLateChangesNothing_DEV21() {
		long id = nextId++;
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		ingest.onCreate(msg(id, OUTAGE, null, false), true);
		ingest.onEdit(msg(id, OUTAGE + " (rollback in progress)", now, false), true);
		ingest.onEdit(msg(id, OUTAGE + " (looking into it)", now.minusSeconds(30), false), true);
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ?", id)).as("the late older edit is skipped").isEqualTo(2);
		dispatcher.dispatchOnce();
		assertThat(dms.sent).isNotEmpty().allSatisfy(s -> assertThat(s.message().text()).contains("rollback in progress").doesNotContain("looking into it"));
	}

	/** R-DEL-10: the same gateway event twice gives one revision and one outcome per member. */
	@Test
	void theSameEventTwiceGivesOneOutcome_DEV21() {
		long id = nextId++;
		ingest.onCreate(msg(id, OUTAGE, null, false), true);
		long decisions = decisionsFor(id);
		ingest.onCreate(msg(id, OUTAGE, null, false), true);
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ?", id)).isEqualTo(1);
		assertThat(decisionsFor(id)).isEqualTo(decisions);
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotHaveDuplicates();
	}

	/** R-DEL-12: deleting a delivered message removes it from the inbox; deleting several (bulk) cancels every queued DM. */
	@Test
	void deletesRemoveFromTheInboxAndCancelQueuedDms_DEV21() {
		long delivered = nextId++;
		ingest.onCreate(msg(delivered, OUTAGE, null, false), true);
		dispatcher.dispatchOnce();
		assertThat(inbox.page(g.guildId, backend, 0)).isNotEmpty();
		ingest.onDelete(delivered);
		assertThat(inbox.page(g.guildId, backend, 0)).as("gone from the inbox").isEmpty();

		dispatcher.clearRateLimits();
		long a = nextId++, b = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("backend"), null, a, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, "sev1: payments API not responding, all requests timing out", List.of(), List.of(),
				false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("devops"), null, b, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, "URGENT: postgres primary is down, orders API failing for all customers", List.of(),
				List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		List.of(a, b).forEach(ingest::onDelete);                                  // what a bulk delete does, message by message
		dms.reset();
		dispatcher.dispatchOnce();
		assertThat(dms.sent).isEmpty();
		assertThat(count(jdbc, "select count(*) from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)"
				+ " where s.message_id in (?, ?) and o.status <> 'CANCELLED'", a, b)).isZero();
	}
}
