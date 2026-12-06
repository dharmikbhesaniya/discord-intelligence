package app.attention.profile;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.discordadapter.UserError;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService.ChannelChoice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ProfileServiceTests {

	static final long GUILD = 900000000000000001L;
	static final long USER = 900000000000000303L;

	@Autowired
	ProfileService profiles;

	@Autowired
	GuildService guilds;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		guilds.installed(GUILD, "Acme Engineering (test)");
	}

	@Test
	void emptyProfileByDefault() {
		assertThat(profiles.profile(GUILD, USER)).isEqualTo(Profile.empty());
	}

	@Test
	void onlyKnownTopicsAreAccepted() {
		assertThatThrownBy(() -> profiles.setTopics(GUILD, USER, Set.of("crypto-moon"), Set.of())).isInstanceOf(UserError.class);
	}

	@Test
	void mutedWinsOverWatched_V_RULE_05() {
		String warning = profiles.setTopics(GUILD, USER, Set.of("design", "kubernetes"), Set.of("kubernetes"));
		Profile p = profiles.profile(GUILD, USER);
		assertThat(p.topics()).containsExactly("design");
		assertThat(p.mutedTopics()).containsExactly("kubernetes");
		assertThat(warning).contains("kubernetes");
	}

	@Test
	void alwaysKeywordIsNotAlsoWatched() {
		profiles.setKeywords(GUILD, USER, List.of("design review", "sev1"), List.of("sev1"));
		Profile p = profiles.profile(GUILD, USER);
		assertThat(p.keywords()).containsExactly("design review");
		assertThat(p.alwaysKeywords()).containsExactly("sev1");
	}

	@Test
	void onlyVisibleChannelsCanBeChosen_V_RULE_04() {
		assertThatThrownBy(() -> profiles.setChannels(GUILD, USER,
				List.of(new ChannelChoice(1, "<#1>", true), new ChannelChoice(2, "<#2>", false)), List.of()))
				.isInstanceOf(UserError.class).hasMessageContaining("<#2>");
		assertThat(profiles.profile(GUILD, USER).channels()).as("nothing saved").isEmpty();
	}

	@Test
	void ignoredWinsOverImportant() {
		profiles.setChannels(GUILD, USER, List.of(new ChannelChoice(1, "<#1>", true), new ChannelChoice(2, "<#2>", true)),
				List.of(new ChannelChoice(2, "<#2>", true)));
		Profile p = profiles.profile(GUILD, USER);
		assertThat(p.channels()).containsEntry(1L, Profile.ChannelLevel.HIGH).containsEntry(2L, Profile.ChannelLevel.IGNORE);
	}

	@Test
	void unknownEventTypeRejected() {
		assertThatThrownBy(() -> profiles.setEventTypes(GUILD, USER, Set.of("PARTY"))).isInstanceOf(UserError.class);
	}

	@Test
	void wholeProfileIsAFewRowsAndClearingRemovesThem() {
		profiles.setTopics(GUILD, USER, Set.of("design", "ui"), Set.of("kubernetes"));
		profiles.setKeywords(GUILD, USER, List.of("figma"), List.of("design review"));
		profiles.setChannels(GUILD, USER, List.of(new ChannelChoice(1, "<#1>", true)), List.of(new ChannelChoice(2, "<#2>", true)));
		profiles.setEventTypes(GUILD, USER, Set.of("MEETING", "DECISION"));
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ?", USER)).isEqualTo(7);

		profiles.setKeywords(GUILD, USER, List.of(), List.of());
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ? and kind = 'KEYWORD'", USER)).isZero();
		assertThat(profiles.deleteAll(GUILD, USER)).isEqualTo(5);
	}
}
