package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import app.attention.FixtureGuild;
import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
@Import(FixtureAccessConfig.class)
class CandidatesIntegrationTests {

	@Autowired CandidateEngine engine;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired GuildService guilds;
	@Autowired OptedInMembers optedIn;
	@Autowired FixtureGuild g;
	@Autowired JdbcClient jdbc;
	@Autowired OptedInMembers optedInCache;
	@Autowired RuleIndexCache indexCache;

	long backend, devops;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		indexCache.clear();
		guilds.installed(g.guildId, "Acme Engineering (test)");
		guilds.setIntelligenceEnabled(g.guildId, 1, 1, true);
		backend = g.member("p-backend");
		devops = g.member("p-devops");
		enrollments.optIn(g.guildId, backend, false, Set.of("redis"), Set.of(), Enrollment.DeliveryMode.IMMEDIATE);
	}

	List<Long> candidates(String text) {
		return engine.candidates(new CandidateInput(g.guildId, g.channel("incidents"), null, devops, text, List.of(), List.of(), false))
				.selected().stream().map(Candidate::userId).toList();
	}

	@Test
	void profileChangesApplyToTheVeryNextMessage_V_RULE_07() {
		assertThat(candidates("postgres replica lag")).isEmpty();
		profiles.setTopics(g.guildId, backend, Set.of("redis", "postgres"), Set.of());
		assertThat(candidates("postgres replica lag")).containsExactly(backend);
		profiles.setKeywords(g.guildId, backend, List.of(), List.of("checkout"));
		assertThat(candidates("checkout broken")).containsExactly(backend);
	}

	@Test
	void pausedLeftAndForgottenMembersAreNeverCandidates() {
		assertThat(candidates("redis down")).containsExactly(backend);
		enrollments.pause(g.guildId, backend);
		assertThat(candidates("redis down")).isEmpty();
		enrollments.resume(g.guildId, backend);
		assertThat(candidates("redis down")).containsExactly(backend);
		enrollments.memberLeft(g.guildId, backend);
		assertThat(candidates("redis down")).isEmpty();
		enrollments.optIn(g.guildId, backend, false, Set.of("redis"), Set.of(), Enrollment.DeliveryMode.IMMEDIATE);
		enrollments.forget(g.guildId, backend);
		assertThat(candidates("redis down")).isEmpty();
	}

	@Test
	void onlyOptedInMembersAreCachedByJda() {
		assertThat(optedIn.shouldCache(g.guildId, backend)).isTrue();
		assertThat(optedIn.shouldCache(g.guildId, devops)).isFalse();
		enrollments.pause(g.guildId, backend);
		assertThat(optedIn.shouldCache(g.guildId, backend)).isFalse();
	}
}
