package app.attention.rules;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.delivery.Dispatcher;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** P62: members' own criteria — words, topics, kinds of message and channels together — through the real pipeline. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class CustomRulesTests {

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

	long nextMessageId = 9_000_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();   // outcomes independent of the clock
		optedInCache.clear();
	}

	long post(String channel, String author, String text) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	Map<String, String> reasons(long messageId) {
		return jdbc.sql("""
				select d.user_id, d.outcome || ' ' || array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ?""").param(messageId).query((rs, i) -> Map.entry(name(rs.getLong(1)), rs.getString(2))).list().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	String name(long id) {
		return g.members.entrySet().stream().filter(e -> e.getValue() == id).findFirst().orElseThrow().getKey();
	}

	CustomRule rule(List<String> phrases, boolean all, Set<String> topics, Set<String> types, CustomRule.Action action) {
		return new CustomRule(null, "test rule", phrases, all, topics, types, Set.of(), action);
	}

	ChannelChoice visible(String channel) {
		return new ChannelChoice(g.channel(channel), "#" + channel, true);
	}

	@Test
	void wordsAndChannelRuleNotifiesRightAwayWhenNothingElseWould() {
		long designer = g.member("p-designer");
		long before = post("general", "p-pm", "the build failed again on main");
		assertThat(reasons(before)).doesNotContainKey("p-designer");

		profiles.addRule(g.guildId, designer, rule(List.of("build failed"), false, Set.of(), Set.of(), CustomRule.Action.NOTIFY),
				List.of(visible("general")));
		long msg = post("general", "p-pm", "the build failed again on main");
		assertThat(reasons(msg).get("p-designer")).startsWith("IMMEDIATE").contains("CUSTOM_NOTIFY:test rule");
		dispatcher.dispatchOnce();
		assertThat(dms.sent.stream().filter(s -> s.userId() == designer).findFirst().orElseThrow().message().text())
				.contains("your rule “test rule”");

		long elsewhere = post("announcements", "p-pm", "the build failed again on main");
		assertThat(reasons(elsewhere)).as("rule is limited to #general").doesNotContainKey("p-designer");
	}

	@Test
	void allWordsMustAppearWhenTheRuleSaysSo() {
		long designer = g.member("p-designer");
		profiles.addRule(g.guildId, designer, rule(List.of("checkout", "slow"), true, Set.of(), Set.of(), CustomRule.Action.NOTIFY), List.of());
		assertThat(reasons(post("general", "p-pm", "checkout looks fine today"))).doesNotContainKey("p-designer");
		assertThat(reasons(post("general", "p-pm", "checkout is slow for EU users")).get("p-designer")).contains("CUSTOM_NOTIFY");
	}

	@Test
	void kindOfMessageAndChannelAloneAreEnough() {
		long designer = g.member("p-designer");
		profiles.addRule(g.guildId, designer, rule(List.of(), false, Set.of(), Set.of("RELEASE"), CustomRule.Action.IMPORTANT),
				List.of(visible("announcements")));
		assertThat(reasons(post("announcements", "p-pm", "v2.4 is released today, deploy finished for all regions")).get("p-designer"))
				.contains("CUSTOM_RULE:test rule");
	}

	@Test
	void neverRuleBeatsTopicsAndEventTypes() {
		long backend = g.member("p-backend");
		String outage = "Production Redis is down on staging, checkout API returning 500 errors";
		assertThat(reasons(post("incidents", "m-engineer-paused", outage))).containsKey("p-backend");
		profiles.addRule(g.guildId, backend, rule(List.of("staging"), false, Set.of(), Set.of(), CustomRule.Action.NEVER), List.of());
		assertThat(reasons(post("incidents", "m-engineer-paused", outage))).doesNotContainKey("p-backend");
	}

	@Test
	void rulesAreValidatedAndBounded() {
		long designer = g.member("p-designer");
		assertThatThrownBy(() -> profiles.addRule(g.guildId, designer, rule(List.of(), false, Set.of(), Set.of(), CustomRule.Action.NOTIFY),
				List.of())).isInstanceOf(UserError.class).hasMessageContaining("at least one condition");
		assertThatThrownBy(() -> profiles.addRule(g.guildId, designer, rule(List.of("x1"), false, Set.of(), Set.of(), CustomRule.Action.NOTIFY),
				List.of(new ChannelChoice(g.channel("leads-private"), "#leads-private", false))))
				.isInstanceOf(UserError.class).hasMessageContaining("channels you can see");
		assertThatThrownBy(() -> profiles.addRule(g.guildId, designer, rule(List.of("x1"), false, Set.of("no-such-topic"), Set.of(),
				CustomRule.Action.NOTIFY), List.of())).isInstanceOf(UserError.class).hasMessageContaining("Unknown topic");
		for (int i = 0; i < CustomRule.MAX_PER_MEMBER; i++) {
			profiles.addRule(g.guildId, designer, rule(List.of("word" + i), false, Set.of(), Set.of(), CustomRule.Action.IMPORTANT), List.of());
		}
		assertThatThrownBy(() -> profiles.addRule(g.guildId, designer, rule(List.of("one more"), false, Set.of(), Set.of(),
				CustomRule.Action.IMPORTANT), List.of())).isInstanceOf(UserError.class).hasMessageContaining("at most");
	}

	@Test
	void rulesCanBeRemovedAndForgetDeletesThem() {
		long designer = g.member("p-designer");
		CustomRule saved = profiles.addRule(g.guildId, designer, rule(List.of("build failed"), false, Set.of(), Set.of(),
				CustomRule.Action.NOTIFY), List.of());
		assertThat(profiles.rules(g.guildId, designer)).extracting(CustomRule::id).containsExactly(saved.id());
		assertThat(profiles.removeRule(g.guildId, designer, saved.id())).isTrue();
		assertThat(reasons(post("general", "p-pm", "the build failed again"))).doesNotContainKey("p-designer");

		profiles.addRule(g.guildId, designer, rule(List.of("build failed"), false, Set.of(), Set.of(), CustomRule.Action.NOTIFY), List.of());
		profiles.deleteAll(g.guildId, designer);
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ? and kind = 'COMPOSITE'", designer)).isZero();
	}

	@Test
	void describeReadsLikeTheRule() {
		CustomRule r = new CustomRule(null, "qa", List.of("deploy failed", "build failed"), false, Set.of(), Set.of("RELEASE"), Set.of(5L),
				CustomRule.Action.NOTIFY);
		assertThat(r.describe()).isEqualTo("“deploy failed” or “build failed” · Releases & deploys · in <#5> → notify me right away");
	}

	CustomRule named(String name, List<String> phrases, Set<String> topics, CustomRule.Action action) {
		return new CustomRule(null, name, phrases, false, topics, Set.of(), Set.of(), action);
	}

	/** DEV-14 (R-RULE-11): the same rule twice is refused, not silently stored again. */
	@Test
	void anIdenticalRuleIsRefused_DEV14() {
		long b = g.member("p-backend");
		profiles.addRule(g.guildId, b, named("“build failed”", List.of("build failed"), Set.of(), CustomRule.Action.NOTIFY), List.of(visible("general")));
		assertThatThrownBy(() -> profiles.addRule(g.guildId, b, named("“build failed”", List.of("Build Failed"), Set.of(), CustomRule.Action.NOTIFY),
				List.of(visible("general")))).isInstanceOf(app.attention.discordadapter.UserError.class).hasMessageContaining("already have");
		assertThat(profiles.rules(g.guildId, b)).hasSize(1);
		// the same words in another channel, or with another action, are different rules
		profiles.addRule(g.guildId, b, named("“build failed”", List.of("build failed"), Set.of(), CustomRule.Action.NOTIFY), List.of(visible("backend")));
		assertThat(profiles.rules(g.guildId, b)).hasSize(2);
	}

	/** DEV-14 (R-RULE-14): a rule that a "never" rule, a mute or an ignored channel would silently overrule says so. */
	@Test
	void conflictsAreExplainedNotSilent_DEV14() {
		long b = g.member("p-backend");
		profiles.addRule(g.guildId, b, named("“staging”", List.of("staging"), Set.of(), CustomRule.Action.NEVER), List.of());
		List<String> w = profiles.conflicts(g.guildId, b, named("“staging” & “down”", List.of("staging", "down"), Set.of(), CustomRule.Action.NOTIFY), Set.of());
		assertThat(w).singleElement().asString().contains("“staging”", "never notify me", "wins");

		assertThat(profiles.conflicts(g.guildId, b, named("“deploy failed”", List.of("deploy failed"), Set.of(), CustomRule.Action.NOTIFY), Set.of()))
				.as("nothing shared, no warning").isEmpty();

		List<String> silencing = profiles.conflicts(g.guildId, b, named("“redis”", List.of(), Set.of("redis"), CustomRule.Action.NEVER), Set.of());
		assertThat(silencing).as("watching a topic is no override: a never rule on it is a plain choice, no warning").isEmpty();

		profiles.setTopics(g.guildId, b, Set.of("backend"), Set.of("redis"));
		assertThat(profiles.conflicts(g.guildId, b, named("redis", List.of(), Set.of("redis"), CustomRule.Action.NOTIFY), Set.of()))
				.singleElement().asString().contains("muted", "redis");

		profiles.setKeywords(g.guildId, b, List.of(), List.of("pagination"));
		assertThat(profiles.conflicts(g.guildId, b, named("“pagination”", List.of("pagination"), Set.of(), CustomRule.Action.NEVER), Set.of()))
				.singleElement().asString().contains("always-notify keyword", "pagination");

		profiles.setChannels(g.guildId, b, List.of(), List.of(visible("random")));
		assertThat(profiles.conflicts(g.guildId, b, named("in #random", List.of("deploy"), Set.of(), CustomRule.Action.NOTIFY), Set.of(g.channel("random"))))
				.anyMatch(x -> x.contains("ignored"));
	}

	/** DEV-14 (R-RULE-09): every part of a rule must match — words, topic, kind and channel. */
	@Test
	void everyPartMustMatch_DEV14() {
		long designer = g.member("p-designer");
		profiles.addRule(g.guildId, designer, new CustomRule(null, "all four", List.of("rollout"), false, Set.of("release"), Set.of("RELEASE"),
				Set.of(), CustomRule.Action.NOTIFY), List.of(visible("announcements")));
		assertThat(reasons(post("announcements", "p-pm", "v2.4 rollout is released, deploy finished for all regions"))).containsKey("p-designer");
		assertThat(reasons(post("general", "p-pm", "v2.5 rollout is released, deploy finished for all regions")).getOrDefault("p-designer", ""))
				.as("wrong channel").doesNotContain("CUSTOM_NOTIFY");
		assertThat(reasons(post("announcements", "p-pm", "v2.6 is released, deploy finished for all regions")).getOrDefault("p-designer", ""))
				.as("word missing").doesNotContain("CUSTOM_NOTIFY");
	}
}
