package app.attention.delivery;

import static app.attention.TestData.count;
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

/** DEV-22 (R-DEL-16…20): a member's and an admin's current choices win over DMs already queued; each server is separate. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class MemberControlTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired app.attention.attention.DecisionQueries decisions;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_600_000;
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
		profiles.setKeywords(g.guildId, backend, List.of(), List.of("kraken"));      // an always-notify keyword
	}

	long post(long guildId, long channelId, String text) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(guildId, channelId, null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	List<FakeDmSender.Sent> dmsTo(long userId) {
		return dms.sent.stream().filter(s -> s.userId() == userId).toList();
	}

	String outcome(long userId, long messageId) {
		return decisions.latestFor(userId, messageId).orElseThrow().outcome();
	}

	/** R-DEL-20: switching to "digest only" while a DM waits moves it to the digest instead of sending it. */
	@Test
	void switchingToDigestOnlyMovesAQueuedDmToTheDigest_DEV22() {
		long id = post(g.guildId, g.channel("backend"), "kraken deploy moved to 5pm today");
		assertThat(outcome(backend, id)).as("fixture: an always-notify DM is queued").isEqualTo("IMMEDIATE");
		enrollments.setDeliveryMode(g.guildId, backend, Enrollment.DeliveryMode.DIGEST_ONLY);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("not sent").isEmpty();
		assertThat(outcome(backend, id)).isEqualTo("DIGEST");
		assertThat(decisions.latestFor(backend, id).orElseThrow().reasons()).contains("DELIVERY_MODE_DEFERRED");
		assertThat(decisions.pendingDigest(g.guildId, backend)).extracting(d -> d.eventId())
				.contains(decisions.latestFor(backend, id).orElseThrow().eventId());
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and last_error = 'MOVED_TO_DIGEST'", backend)).isEqualTo(1);
	}

	/** The same rules as the decision table: "important only" still lets an always-notify DM through, and a critical outage always goes. */
	@Test
	void currentModeStillLetsImportantAndCriticalDmsThrough_DEV22() {
		post(g.guildId, g.channel("backend"), "kraken deploy moved to 5pm today");
		enrollments.setDeliveryMode(g.guildId, backend, Enrollment.DeliveryMode.IMPORTANT_ONLY);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("always-notify is important").hasSize(1);

		dms.reset();
		dispatcher.clearRateLimits();
		jdbc.sql("update delivery_outbox set next_attempt_at = now()").update();
		post(g.guildId, g.channel("incidents"), OUTAGE);
		enrollments.setDeliveryMode(g.guildId, backend, Enrollment.DeliveryMode.DIGEST_ONLY);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("a critical outage still interrupts").hasSize(1);
	}

	/** R-DEL-16, R-DEL-17: pausing or forgetting in one server changes nothing in another. */
	@Test
	void pauseAndForgetInOneServerLeaveTheOtherAlone_DEV22() {
		// The fixture's access check looks at the channel only, so S2 reuses a channel id the member can open there.
		long s2 = g.guildId + 1, s2Channel = g.channel("incidents");
		guilds.installed(s2, "Second server (test)");
		guilds.setIntelligenceEnabled(s2, 1, 1, true);
		guilds.setIncludedChannels(s2, 1, 2, Set.of(s2Channel));
		enrollments.optIn(s2, backend, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		optedInCache.clear();

		enrollments.pause(g.guildId, backend);
		long inS1 = post(g.guildId, g.channel("incidents"), OUTAGE);
		long inS2 = post(s2, s2Channel, OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("only S2's alert while paused in S1").singleElement()
				.satisfies(s -> assertThat(s.message().text()).contains("Second server"));
		assertThat(decisions.latestFor(backend, inS1).map(d -> d.outcome())).as("nothing pushed in S1").isNotEqualTo(java.util.Optional.of("IMMEDIATE"));

		enrollments.forget(g.guildId, backend);
		assertThat(enrollments.find(g.guildId, backend)).isEmpty();
		assertThat(enrollments.find(s2, backend)).map(Enrollment::status).contains(Enrollment.Status.OPTED_IN);
		assertThat(decisions.latestFor(backend, inS2)).as("S2's history stays").isPresent();
		assertThat(count(jdbc, "select count(*) from decision where guild_id = ? and user_id = ?", g.guildId, backend)).isZero();
	}

	/** R-DEL-18: a member who left gets nothing until they opt in again; others are unaffected. */
	@Test
	void aMemberWhoLeftGetsNothingUntilTheyOptInAgain_DEV22() {
		enrollments.memberLeft(g.guildId, backend);
		optedInCache.clear();
		post(g.guildId, g.channel("incidents"), OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).isEmpty();
		assertThat(dms.recipients()).as("the others still get it").isNotEmpty();

		dms.reset();
		dispatcher.clearRateLimits();
		enrollments.optIn(g.guildId, backend, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		optedInCache.clear();
		post(g.guildId, g.channel("backend"), "sev1: payments API not responding, all requests timing out");
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).as("after opting in again").hasSize(1);
	}

	/** A member can choose to get the bot's DM even when Discord already pinged them for the mention (default: skipped). */
	@Test
	void aMemberCanAskForTheBotsDmOnTopOfDiscordsPing() {
		long first = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("backend"), null, first, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, "<@" + backend + "> can you check the payments API errors right now?", List.of(backend),
				List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		assertThat(decisions.latestFor(backend, first).orElseThrow().reasons()).as("default: Discord's ping is enough")
				.contains("NATIVE_PING_DUPLICATE");

		enrollments.setSkipNativePings(g.guildId, backend, false);
		assertThat(enrollments.find(g.guildId, backend).orElseThrow().skipNativePings()).isFalse();
		long second = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("backend"), null, second, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, "<@" + backend + "> can you check the orders API errors right now?", List.of(backend),
				List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		var d = decisions.latestFor(backend, second).orElseThrow();
		assertThat(d.reasons()).doesNotContain("NATIVE_PING_DUPLICATE");
		assertThat(d.outcome()).as("the bot's own DM too").isEqualTo("IMMEDIATE");
		dispatcher.dispatchOnce();
		assertThat(dmsTo(backend)).isNotEmpty();
	}
}
