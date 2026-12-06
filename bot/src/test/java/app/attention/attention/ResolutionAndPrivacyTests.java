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

/** V-DEC-10 (resolved before sending), cluster reopening, V-PRIV-04 (no ids of non-members). */
@IntegrationTest
@Import(PipelineTestConfig.class)
class ResolutionAndPrivacyTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String RESOLVED = "Update: Redis is back up, error rate back to normal";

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

	long nextId = 95_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
	}

	long post(String text, List<String> mentions) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, mentions.stream().map(g::member).toList(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE), true);
		return id;
	}

	@Test
	void outageResolvedBeforeTheDmLeavesIsNotSent_V_DEC_10() {
		post(OUTAGE, List.of());
		post(RESOLVED, List.of());
		dispatcher.dispatchOnce();
		assertThat(dms.sent).as("no stale 'it is down' alert").isEmpty();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where last_error = 'RESOLVED_BEFORE_SEND'")).isPositive();
	}

	@Test
	void outageAgainAfterResolutionAlertsAgain() {
		post(OUTAGE, List.of());
		dispatcher.dispatchOnce();
		assertThat(dms.sent).isNotEmpty();
		dms.reset();
		dispatcher.clearRateLimits();
		post(RESOLVED, List.of());
		post("Redis is down again, checkout failing with 500 errors", List.of());
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).as("reopened incident escalates past the cooldown").contains(g.member("p-backend"), g.member("p-devops"));
	}

	@Test
	void mentionsOfMembersWhoNeverOptedInAreNotStored_V_PRIV_04() {
		long id = post("can you check this", List.of("m-guest", "p-backend"));
		String mentions = jdbc.sql("select mentions->'users' ::text from source_event where message_id = ?").param(id).query(String.class).single();
		assertThat(mentions).contains(String.valueOf(g.member("p-backend"))).doesNotContain(String.valueOf(g.member("m-guest")));
	}
}
