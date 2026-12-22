package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

/** The scenes of bot/docs/demo-script.md, run through the real pipeline. The script's expected outcomes come from here. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class DemoScriptTests {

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

	long nextId = 99_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		// The demo runs in the daytime; without this, outcomes depend on the clock (quiet hours have their own tests).
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		optedInCache.clear();
	}

	/** Posts one message and returns persona → outcome (only personas the bot decided about). */
	Map<String, String> scene(String channel, String author, String text, List<String> mentions) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, mentions.stream().map(g::member).toList(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE), true);
		Map<String, String> out = new TreeMap<>();
		jdbc.sql("select d.user_id, d.outcome from decision d join source_event s using (event_id) where s.message_id = ?").param(id)
				.query((rs, i) -> Map.entry(rs.getLong(1), rs.getString(2))).list()
				.forEach(e -> out.put(g.members.entrySet().stream().filter(m -> m.getValue().equals(e.getKey())).findFirst().orElseThrow().getKey(),
						e.getValue()));
		System.out.println("SCENE " + channel + " «" + text + "» → " + out);
		return out;
	}

	@Test
	void scene1_outage() {
		assertThat(scene("incidents", "m-engineer-paused", "Production Redis is down, checkout API returning 500 errors for everyone", List.of()))
				.containsEntry("p-backend", "IMMEDIATE").containsEntry("p-devops", "IMMEDIATE").containsEntry("p-pm", "IMMEDIATE")
				.doesNotContainKeys("p-designer", "p-moderator");
	}

	@Test
	void scene2_chatterIsNeverPushed() {
		assertThat(scene("random", "p-backend", "lol this meme about kubernetes is too real", List.of()).values()).doesNotContain("IMMEDIATE");
	}

	@Test
	void scene3_imminentDeadline() {
		Map<String, String> out = scene("announcements", "p-backend", "Hackathon registration closes in 20 minutes! Sign up now", List.of());
		assertThat(out).containsEntry("p-moderator", "IMMEDIATE");
		assertThat(out.get("p-pm")).as("PM is digest-only and this isn't critical").isNotEqualTo("IMMEDIATE");
	}

	@Test
	void scene4_noDoublePingForADirectMention() {
		Map<String, String> out = scene("design", "p-pm", "@p-designer please review the onboarding mockups by Friday", List.of("p-designer"));
		assertThat(out).containsEntry("p-designer", "SUPPRESS");
		assertThat(out.values()).doesNotContain("IMMEDIATE");
	}

	@Test
	void scene5_calmDecisionGoesToTheDigest() {
		assertThat(scene("leads-private", "p-moderator", "We decided to delay the v2.4 launch by one week because of the payment bug", List.of()))
				.containsEntry("p-pm", "DIGEST").doesNotContainKeys("p-backend", "p-devops", "p-designer");
	}

	@Test
	void scene6_mutedTopicIsRespected() {
		assertThat(scene("design", "p-pm", "Workshop on Kubernetes basics next week, sign up if you want a seat", List.of()))
				.doesNotContainKey("p-designer");
	}

	/** DEV-10 (R-LANG-04): a request addressed to one person isn't urgent for a bystander who watches the topic. */
	@Test
	void aRequestToSomeoneElseDoesntInterruptBystanders_R_LANG_04() {
		Map<String, String> out = scene("backend", "p-pm", "@p-devops can you review the API PR before EOD?", List.of("p-devops"));
		assertThat(out.get("p-backend")).as("p-backend watches api but wasn't asked").isNotEqualTo("IMMEDIATE");
	}
}
