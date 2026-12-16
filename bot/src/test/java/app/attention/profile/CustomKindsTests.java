package app.attention.profile;

import static app.attention.TestData.count;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** P67: a member's own kind of message counts like a built-in kind they follow; urgency still decides how loud. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class CustomKindsTests {

	@Autowired IngestService ingest;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired JdbcClient jdbc;

	long nextMessageId = 9_950_000;
	long designer;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();   // independent of the clock
		optedInCache.clear();
		designer = g.member("p-designer");
	}

	long post(String channel, String text) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	String designerDecision(long messageId) {
		return jdbc.sql("""
				select d.outcome || ' ' || array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ?""").params(messageId, designer).query(String.class).optional().orElse(null);
	}

	@Test
	void aCalmMatchIsKeptAndAnUrgentOneInterrupts() {
		String calm = "a customer asked about a refund for their order from last week";
		assertThat(designerDecision(post("general", calm))).as("nothing the designer follows").isNull();

		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "refund, chargeback, angry customer");
		String kept = designerDecision(post("general", calm + " #2"));
		assertThat(kept).contains("CUSTOM_KIND:Customer complaints").doesNotStartWith("IMMEDIATE");

		String loud = designerDecision(post("general", "chargeback spike right now, customers can't pay, this is urgent"));
		assertThat(loud).startsWith("IMMEDIATE").contains("CUSTOM_KIND:Customer complaints");
	}

	@Test
	void unfollowedOrRemovedKindsStopMatching() {
		CustomKind kind = profiles.addCustomKind(g.guildId, designer, "Customer complaints", "refund, chargeback");
		profiles.setFollowedCustomKinds(g.guildId, designer, Set.of());
		assertThat(profiles.profile(g.guildId, designer).customKinds()).singleElement().satisfies(k -> assertThat(k.following()).isFalse());
		assertThat(designerDecision(post("general", "chargeback spike right now, customers can't pay, this is urgent"))).isNull();

		profiles.setFollowedCustomKinds(g.guildId, designer, Set.of(kind.id()));
		assertThat(designerDecision(post("general", "another chargeback right now, customers can't pay, urgent"))).isNotNull();

		assertThat(profiles.removeCustomKind(g.guildId, designer, kind.id())).isTrue();
		assertThat(profiles.profile(g.guildId, designer).customKinds()).isEmpty();
		assertThat(designerDecision(post("general", "third chargeback right now, customers can't pay, urgent"))).isNull();
	}

	@Test
	void namesAndWordsAreValidated() {
		assertThatThrownBy(() -> profiles.addCustomKind(g.guildId, designer, "Deadlines", "due"))
				.isInstanceOf(UserError.class).hasMessageContaining("built-in");
		assertThatThrownBy(() -> profiles.addCustomKind(g.guildId, designer, "incident", "fire"))
				.isInstanceOf(UserError.class).hasMessageContaining("built-in");
		assertThatThrownBy(() -> profiles.addCustomKind(g.guildId, designer, "Hiring", " , "))
				.isInstanceOf(UserError.class).hasMessageContaining("at least one word");
		profiles.addCustomKind(g.guildId, designer, "Hiring", "job opening, we're hiring");
		assertThatThrownBy(() -> profiles.addCustomKind(g.guildId, designer, "hiring", "recruiting"))
				.isInstanceOf(UserError.class).hasMessageContaining("already have");
		for (int i = 1; i < CustomKind.MAX_PER_MEMBER; i++) {
			profiles.addCustomKind(g.guildId, designer, "Kind " + i, "word" + i);
		}
		assertThatThrownBy(() -> profiles.addCustomKind(g.guildId, designer, "One more", "extra"))
				.isInstanceOf(UserError.class).hasMessageContaining("at most");
	}

	@Test
	void forgetDeletesThem() {
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "refund");
		profiles.deleteAll(g.guildId, designer);
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ? and kind = 'CUSTOM_KIND'", designer)).isZero();
	}
}
