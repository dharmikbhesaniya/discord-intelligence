package app.attention.events;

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
import app.attention.delivery.Dispatcher;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** "All channels" mode: the bot reads every channel it can see, minus skipped ones; private ones only when allowed (V-ING-04). */
@IntegrationTest
@Import(PipelineTestConfig.class)
class ChannelScopeTests {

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

	long nextMessageId = 8_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		guilds.setIncludedChannels(g.guildId, 1, version(), Set.of(g.channel("backend")));   // only #backend selected
	}

	int version() {
		return guilds.policy(g.guildId).version();
	}

	IngestGate.Verdict post(String channel, String text, boolean privateChannel) {
		return ingest.onCreate(message(channel, text), true, privateChannel);
	}

	IncomingMessage message(String channel, String text) {
		return new IncomingMessage(g.guildId, g.channel(channel), null, nextMessageId++, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
	}

	@Test
	void allChannelsReadsChannelsNobodySelected() {
		assertThat(post("general", OUTAGE, false)).isEqualTo(IngestGate.Verdict.DROP_CHANNEL_NOT_INCLUDED);

		guilds.setAllChannels(g.guildId, 1, version(), true);
		assertThat(post("general", OUTAGE, false)).isEqualTo(IngestGate.Verdict.STORE);
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(g.member("p-backend"));
	}

	@Test
	void skippedChannelsAreNeverRead() {
		guilds.setAllChannels(g.guildId, 1, version(), true);
		guilds.setExcludedChannels(g.guildId, 1, version(), Set.of(g.channel("general")));
		assertThat(post("general", OUTAGE, false)).isEqualTo(IngestGate.Verdict.DROP_CHANNEL_NOT_INCLUDED);
		assertThat(post("random", OUTAGE, false)).isEqualTo(IngestGate.Verdict.STORE);
		assertThat(count(jdbc, "select count(*) from source_event where channel_id = ?", g.channel("general"))).isZero();
	}

	@Test
	void privateChannelsOnlyWhenAllowedAndOnlyForMembersWhoCanSeeThem() {
		guilds.setAllChannels(g.guildId, 1, version(), true);
		assertThat(post("hr-private", OUTAGE, true)).as("private channels skipped by default")
				.isEqualTo(IngestGate.Verdict.DROP_CHANNEL_NOT_INCLUDED);

		guilds.setExcludePrivate(g.guildId, 1, version(), false);
		assertThat(post("hr-private", OUTAGE, true)).isEqualTo(IngestGate.Verdict.STORE);
		dispatcher.dispatchOnce();
		List<Long> decided = jdbc.sql("select distinct user_id from decision").query(Long.class).list();
		assertThat(decided).as("someone who can see #hr-private was considered").isNotEmpty();
		assertThat(decided).allSatisfy(u -> assertThat(g.canView(u, g.channel("hr-private"))).isTrue());
		assertThat(dms.recipients()).allSatisfy(u -> assertThat(g.canView(u, g.channel("hr-private"))).isTrue());
	}

	@Test
	void unknownPrivacyIsTreatedAsPrivate() {
		guilds.setAllChannels(g.guildId, 1, version(), true);
		assertThat(ingest.onCreate(message("general", OUTAGE), true)).isEqualTo(IngestGate.Verdict.DROP_CHANNEL_NOT_INCLUDED);
	}

	@Test
	void selectedModeIgnoresTheSkipListAndSkippingOverridesASelection() {
		guilds.setExcludedChannels(g.guildId, 1, version(), Set.of(g.channel("backend")));
		GuildPolicy p = guilds.policy(g.guildId);
		assertThat(p.includedChannels()).doesNotContain(g.channel("backend"));
		assertThat(p.excludedChannels()).containsExactly(g.channel("backend"));
		assertThat(p.reads(g.channel("backend"), false)).isFalse();
	}

	@Test
	void readsFollowsTheMode() {
		GuildPolicy selected = new GuildPolicy(1, true, true, 24, 30, 1, Set.of(10L), false);
		assertThat(selected.reads(10, true)).isTrue();
		assertThat(selected.reads(11, false)).isFalse();
		GuildPolicy all = new GuildPolicy(1, true, true, 24, 30, 1, Set.of(), false, true, true, Set.of(12L));
		assertThat(all.reads(11, false)).isTrue();
		assertThat(all.reads(12, false)).isFalse();
		assertThat(all.reads(13, true)).isFalse();
		GuildPolicy allWithPrivate = new GuildPolicy(1, true, true, 24, 30, 1, Set.of(), false, true, false, Set.of());
		assertThat(allWithPrivate.reads(13, true)).isTrue();
	}
}
