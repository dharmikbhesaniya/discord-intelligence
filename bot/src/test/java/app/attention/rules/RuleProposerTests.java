package app.attention.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.TestData;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import app.attention.profile.TopicCatalog;
import app.attention.understanding.Understanding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Drafts from an example message or a member's own words (P62). Drafts are always shown for editing before saving. */
@IntegrationTest
@org.springframework.context.annotation.Import(PipelineTestConfig.class)
class RuleProposerTests {

	@Autowired TopicCatalog topics;
	@Autowired Understanding understanding;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired FixtureGuild g;
	@Autowired JdbcClient jdbc;

	RuleProposer proposer;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		FixtureSetup.install(g, guilds, enrollments, profiles);
		proposer = new RuleProposer(topics);
	}

	@Test
	void plainWordsBecomeKindsTopicsQuotedPhrasesAndChannels() {
		topics.put(g.guildId, 1, "prod", "production, live");
		CustomRule r = proposer.fromDescription(g.guildId, "alert me right away when prod is down or \"deploy failed\" in #qa-alerts",
				Map.of("qa-alerts", 555L));
		assertThat(r.phrases()).containsExactly("deploy failed");
		assertThat(r.eventTypes()).contains("INCIDENT");
		assertThat(r.topics()).contains("prod");
		assertThat(r.channels()).containsExactly(555L);
		assertThat(r.action()).isEqualTo(CustomRule.Action.NOTIFY);
	}

	@Test
	void hiddenChannelNamesAreNotResolved() {
		CustomRule r = proposer.fromDescription(g.guildId, "tell me about releases in #secret-room", Map.of("qa-alerts", 555L));
		assertThat(r.channels()).isEmpty();
		assertThat(r.eventTypes()).containsExactly("RELEASE");
		assertThat(r.action()).isEqualTo(CustomRule.Action.IMPORTANT);
	}

	@Test
	void negativeWordsMeanNever() {
		CustomRule r = proposer.fromDescription(g.guildId, "don't notify me about kubernetes workshops", Map.of());
		assertThat(r.action()).isEqualTo(CustomRule.Action.NEVER);
		assertThat(r.topics()).contains("kubernetes");
	}

	@Test
	void withNothingRecognisedTheDistinctiveWordsAreUsed() {
		CustomRule r = proposer.fromDescription(g.guildId, "let me know about the quarterly offsite", Map.of());
		assertThat(r.phrases()).contains("quarterly", "offsite");
	}

	@Test
	void anExampleMessageProposesItsKindTopicsChannelAndUrgency() {
		String text = "Production Redis is down, checkout API returning 500 errors for everyone";
		CustomRule r = proposer.fromMessage(g.guildId, text, 777L, understanding.rulesOnly(text, false));
		assertThat(r.eventTypes()).containsExactly("INCIDENT");
		assertThat(r.topics()).contains("redis", "api");
		assertThat(r.channels()).containsExactly(777L);
		assertThat(r.action()).isEqualTo(CustomRule.Action.NOTIFY);
		r.validate();
	}

	@Test
	void anExampleWithoutAKindFallsBackToItsWords() {
		String text = "the quarterly offsite agenda is ready";
		CustomRule r = proposer.fromMessage(g.guildId, text, 777L, understanding.rulesOnly(text, false));
		assertThat(r.phrases()).isNotEmpty().allSatisfy(p -> assertThat(p).hasSizeGreaterThanOrEqualTo(4));
		r.validate();
	}
}
