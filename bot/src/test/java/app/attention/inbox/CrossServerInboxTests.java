package app.attention.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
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
import app.attention.attention.DecisionQueries;
import app.attention.delivery.Dispatcher;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.MemberPreferences;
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

/** DEV-25: one personal inbox across a member's servers, and an optional combined digest. Each server's own rules still apply. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class CrossServerInboxTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String RELEASE = "v2.3 is live! Release notes in the changelog";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired InboxService inbox;
	@Autowired DigestService digests;
	@Autowired DecisionQueries decisions;
	@Autowired MemberPreferences preferences;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_500_000;
	long s1, s2, backend, pm;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		s1 = g.guildId;
		s2 = server(1, "Labs (test)");
		backend = g.member("p-backend");
		pm = g.member("p-pm");
		enrollments.optIn(s2, backend, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		optedInCache.clear();
	}

	/** A second server; the fixture's access check looks at channels only, so it reuses the fixture's channel ids. */
	long server(int n, String name) {
		long id = g.guildId + n;
		guilds.installed(id, name);
		guilds.setIntelligenceEnabled(id, 1, 1, true);
		guilds.setIncludedChannels(id, 1, 2, Set.of(g.channel("incidents"), g.channel("announcements")));
		return id;
	}

	long post(long guildId, String channel, String author, String text) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(guildId, g.channel(channel), null, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	InboxService.Everywhere all(long user, InboxService.Filter f) {
		return inbox.everywhere(user, guildId -> true, f, 0);
	}

	@Test
	void oneInboxShowsTheMembersItemsFromEveryServer_DEV25() {
		post(s1, "incidents", "m-engineer-paused", OUTAGE);
		post(s2, "incidents", "m-engineer-paused", OUTAGE);
		var everything = all(backend, InboxService.Filter.ANY);
		assertThat(everything.items()).extracting(i -> i.decision().guildId()).contains(s1, s2);
		assertThat(everything.items()).extracting(i -> i.decision().createdAt()).isSortedAccordingTo(java.util.Comparator.reverseOrder());
		assertThat(everything.unavailable()).isEmpty();

		assertThat(all(backend, new InboxService.Filter(s2, null, null, 7)).items()).isNotEmpty()
				.allSatisfy(i -> assertThat(i.decision().guildId()).isEqualTo(s2));
		assertThat(all(backend, new InboxService.Filter(null, "RELEASE", null, 7)).items()).isEmpty();
		assertThat(all(backend, new InboxService.Filter(null, "INCIDENT", "IMMEDIATE", 7)).items()).hasSize(everything.items().size());
	}

	/** Leaving a server, the bot being removed, or no longer being a member: its items go, and it's listed as unavailable. */
	@Test
	void serversTheMemberCantUseAnyMoreAreUnavailable_DEV25() {
		long s3 = server(2, "Old Co (test)");
		enrollments.optIn(s3, backend, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		long s4 = server(3, "Never joined (test)");
		optedInCache.clear();
		post(s1, "incidents", "m-engineer-paused", OUTAGE);
		post(s2, "incidents", "m-engineer-paused", OUTAGE);
		post(s3, "incidents", "m-engineer-paused", OUTAGE);
		post(s4, "incidents", "m-engineer-paused", OUTAGE);
		assertThat(all(backend, InboxService.Filter.ANY).items()).extracting(i -> i.decision().guildId()).contains(s1, s2, s3)
				.doesNotContain(s4);

		enrollments.memberLeft(s2, backend);
		guilds.removed(s3);
		var after = all(backend, InboxService.Filter.ANY);
		assertThat(after.items()).extracting(i -> i.decision().guildId()).containsOnly(s1);
		assertThat(after.unavailable()).extracting(InboxService.Unavailable::guildId, InboxService.Unavailable::reason)
				.containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(s2, "LEFT"), org.assertj.core.groups.Tuple.tuple(s3, "BOT_REMOVED"));

		var notMember = inbox.everywhere(backend, guildId -> guildId != s1, InboxService.Filter.ANY, 0);
		assertThat(notMember.items()).isEmpty();
		assertThat(notMember.unavailable()).extracting(InboxService.Unavailable::reason).contains("NOT_A_MEMBER");
	}

	/** Combined digest on: one DM with a heading per server; off (the default): one digest per server, as before. */
	@Test
	void aCombinedDigestIsOneDmWithAHeadingPerServer_DEV25() {
		enrollments.optIn(s2, pm, false, Set.of("release"), Set.of("RELEASE", "ANNOUNCEMENT"), Enrollment.DeliveryMode.DIGEST_ONLY);
		optedInCache.clear();
		jdbc.sql("update member_enrollment set last_digest_on = current_date + 1 where user_id <> ?").param(pm).update();
		jdbc.sql("update member_enrollment set digest_time = '16:00', timezone = 'UTC' where user_id = ?").param(pm).update();
		post(s1, "announcements", "p-backend", RELEASE);
		post(s2, "announcements", "p-backend", "v9.1 is live! Release notes in the changelog");
		assertThat(decisions.pendingDigest(s1, pm)).as("fixture: digest item in S1").isNotEmpty();
		assertThat(decisions.pendingDigest(s2, pm)).as("fixture: digest item in S2").isNotEmpty();
		assertThat(preferences.combineDigests(pm)).as("off by default").isFalse();
		preferences.setCombineDigests(pm, true);

		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).isEqualTo(1);
		assertThat(dms.sent).singleElement().satisfies(s -> {
			assertThat(s.userId()).isEqualTo(pm);
			assertThat(s.message().text()).contains("**Acme Engineering (test)**", "**Labs (test)**", "v2.3 is live", "v9.1 is live");
			assertThat(s.message().text().length()).isLessThanOrEqualTo(2000);
		});
		assertThat(decisions.pendingDigest(s1, pm)).isEmpty();
		assertThat(decisions.pendingDigest(s2, pm)).isEmpty();
		assertThat(digests.runDue(at.plusSeconds(60))).as("once per day").isZero();
	}

	@Test
	void withoutCombiningEachServerSendsItsOwnDigest_DEV25() {
		enrollments.optIn(s2, pm, false, Set.of("release"), Set.of("RELEASE", "ANNOUNCEMENT"), Enrollment.DeliveryMode.DIGEST_ONLY);
		optedInCache.clear();
		jdbc.sql("update member_enrollment set last_digest_on = current_date + 1 where user_id <> ?").param(pm).update();
		jdbc.sql("update member_enrollment set digest_time = '16:00', timezone = 'UTC' where user_id = ?").param(pm).update();
		post(s1, "announcements", "p-backend", RELEASE);
		post(s2, "announcements", "p-backend", "v9.1 is live! Release notes in the changelog");
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).isEqualTo(2);
	}

	/** The preference is personal data: it goes when the member has no server left. */
	@Test
	void thePreferenceGoesWhenTheMemberForgetsTheirLastServer_DEV25() {
		preferences.setCombineDigests(backend, true);
		enrollments.forget(s1, backend);
		assertThat(preferences.combineDigests(backend)).as("still in S2").isTrue();
		enrollments.forget(s2, backend);
		assertThat(jdbc.sql("select count(*) from member_preference where user_id = ?").param(backend).query(Long.class).single()).isZero();
	}
}
