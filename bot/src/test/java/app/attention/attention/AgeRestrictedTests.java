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
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.inbox.InboxService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Age-restricted (NSFW) channels are excluded unless the server's admin turned them on AND the member did too. Discord's age
 * gate is per person, so a member who can view such a channel isn't alerted about it unless they asked to be.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class AgeRestrictedTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired DecisionQueries decisions;
	@Autowired InboxService inbox;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_050_000;
	long backend, channel;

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
		channel = g.channel("incidents");
		access.ageRestricted.add(channel);                               // #incidents is marked age-restricted in Discord
	}

	long post() {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, channel, null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, OUTAGE, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE,
				new IncomingMessage.Extras(List.of(), List.of(), List.of(), true)), true);
		return id;
	}

	void serverAllows(boolean on) {
		var s = guilds.policy(g.guildId).sources();
		guilds.setSources(g.guildId, 1, guilds.policy(g.guildId).version(),
				new GuildPolicy.Sources(s.embeds(), s.attachmentNames(), s.forumTags(), s.scheduledEvents(), on));
	}

	@Test
	void offByDefaultForTheServerNothingIsStored() {
		assertThat(guilds.policy(g.guildId).sources().ageRestricted()).isFalse();
		long id = post();
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ?", id)).isZero();
		assertThat(decisions.latestFor(backend, id)).isEmpty();
	}

	@Test
	void theServerOnStillNeedsEachMembersOwnOptIn() {
		serverAllows(true);
		assertThat(enrollments.find(g.guildId, backend).orElseThrow().ageRestrictedOptIn()).as("members: off by default").isFalse();
		long before = post();
		assertThat(decisions.latestFor(backend, before)).as("not opted in: never considered").isEmpty();

		enrollments.setAgeRestrictedOptIn(g.guildId, backend, true);
		long after = post();
		assertThat(decisions.latestFor(backend, after)).isPresent();
		dispatcher.dispatchOnce();
		assertThat(dms.sent).filteredOn(s -> s.userId() == backend).isNotEmpty();
	}

	@Test
	void optingOutCancelsAQueuedDmAndHidesItFromTheInbox() {
		serverAllows(true);
		enrollments.setAgeRestrictedOptIn(g.guildId, backend, true);
		long id = post();
		assertThat(decisions.latestFor(backend, id).orElseThrow().outcome()).isEqualTo("IMMEDIATE");
		assertThat(inbox.page(g.guildId, backend, 0)).isNotEmpty();
		enrollments.setAgeRestrictedOptIn(g.guildId, backend, false);
		dispatcher.dispatchOnce();
		assertThat(dms.sent).filteredOn(s -> s.userId() == backend).isEmpty();
		assertThat(count(jdbc, "select count(*) from delivery_outbox where user_id = ? and last_error = 'AGE_RESTRICTED'", backend)).isEqualTo(1);
		assertThat(inbox.page(g.guildId, backend, 0)).as("hidden once opted out").isEmpty();

		enrollments.setAgeRestrictedOptIn(g.guildId, backend, true);
		serverAllows(false);
		assertThat(inbox.page(g.guildId, backend, 0)).as("hidden when the server turns it off").isEmpty();
	}
}
