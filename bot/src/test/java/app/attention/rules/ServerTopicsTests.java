package app.attention.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import app.attention.profile.TopicCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** P63: topics an admin adds for this server (e.g. qa) work like built-in ones. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class ServerTopicsTests {

	@Autowired TopicCatalog topics;
	@Autowired IngestService ingest;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired JdbcClient jdbc;

	long nextMessageId = 9_500_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
	}

	long post(String channel, String text) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	List<String> reasonsFor(long messageId, String member) {
		return jdbc.sql("""
				select unnest(d.reason_codes) from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?""")
				.params(messageId, g.member(member)).query(String.class).list();
	}

	@Test
	void aMemberWatchingAServerTopicIsMatchedByItsWords() {
		long backend = g.member("p-backend");
		topics.put(g.guildId, 1, "qa", "staging, test env");
		profiles.setTopics(g.guildId, backend, Set.of("qa", "backend"), Set.of());
		assertThat(reasonsFor(post("backend", "the staging database migration is running long, please check"), "p-backend"))
				.contains("TOPIC:qa");
	}

	@Test
	void namesAreValidatedAndBuiltInsCantBeReplaced() {
		assertThatThrownBy(() -> topics.put(g.guildId, 1, "redis", "cache")).isInstanceOf(UserError.class).hasMessageContaining("built-in");
		assertThatThrownBy(() -> topics.put(g.guildId, 1, "x", "y y")).isInstanceOf(UserError.class);
		assertThat(topics.put(g.guildId, 1, "Prod Env", "production, live")).containsExactly("prod env", "production", "live");
		assertThat(topics.serverTopics(g.guildId)).containsKey("prod-env");
		assertThat(topics.contains(g.guildId, "prod-env")).isTrue();
		assertThat(topics.contains(g.guildId + 1, "prod-env")).as("per server").isFalse();
	}

	@Test
	void removingATopicTakesItOutOfMembersProfiles() {
		long backend = g.member("p-backend");
		topics.put(g.guildId, 1, "qa", "staging");
		profiles.setTopics(g.guildId, backend, Set.of("qa", "backend"), Set.of());
		assertThat(topics.remove(g.guildId, 1, "qa")).isTrue();
		assertThat(profiles.profile(g.guildId, backend).topics()).containsExactly("backend");
		assertThat(reasonsFor(post("backend", "the staging database migration is running long"), "p-backend")).doesNotContain("TOPIC:qa");
	}
}
