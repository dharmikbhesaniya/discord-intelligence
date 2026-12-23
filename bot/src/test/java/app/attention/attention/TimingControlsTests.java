package app.attention.attention;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.delivery.Dispatcher;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.inbox.ReminderService;
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * DEV-28: a member's own timing controls: snooze one rule or kind, follow something temporarily, give a rule "digest only"
 * priority, and ask for a reminder. All explicit, all per member; Quiet mode and quiet hours still win.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class TimingControlsTests {

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired DecisionQueries decisions;
	@Autowired ReminderService reminders;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired app.attention.profile.ProfileTimingService timing;
	@Autowired OptedInMembers optedInCache;
	@Autowired org.springframework.context.ApplicationEventPublisher events;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_200_000;
	long backend, devops;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null, timezone = 'UTC'").update();
		optedInCache.clear();
		backend = g.member("p-backend");
		devops = g.member("p-devops");
	}

	long post(String channel, String text) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	boolean matched(long user, long messageId, String reasonPart) {
		return decisions.latestFor(user, messageId).map(d -> d.reasons().stream().anyMatch(r -> r.contains(reasonPart))).orElse(false);
	}

	UUID rule(long user, String name, String phrase, CustomRule.Action action) {
		return profiles.addRule(g.guildId, user, new CustomRule(null, name, List.of(phrase), false, Set.of(), Set.of(), Set.of(), action),
				List.of()).id();
	}

	@Test
	void aSnoozedRuleDoesntMatchUntilItEndsOrIsResumed_DEV28() {
		UUID mine = rule(backend, "Kraken", "kraken", CustomRule.Action.IMPORTANT);
		rule(devops, "Kraken", "kraken", CustomRule.Action.IMPORTANT);
		Instant until = timing.snoozeRule(g.guildId, backend, mine, Duration.ofHours(1));
		assertThat(until).isAfter(Instant.now().plus(Duration.ofMinutes(59)));
		assertThat(timing.snoozes(g.guildId, backend)).containsKey(mine);
		assertThat(profiles.profile(g.guildId, backend).rules()).as("still listed in settings").extracting(CustomRule::id).contains(mine);

		long during = post("backend", "the kraken deploy is ready for review");
		assertThat(matched(backend, during, "Kraken")).as("snoozed").isFalse();
		assertThat(matched(devops, during, "Kraken")).as("others unaffected").isTrue();

		timing.resumeRule(g.guildId, backend, mine);
		long after = post("backend", "the kraken deploy is ready for review again");
		assertThat(matched(backend, after, "Kraken")).isTrue();
		assertThatThrownBy(() -> timing.snoozeRule(g.guildId, devops, mine, Duration.ofHours(1))).as("only your own")
				.isInstanceOf(UserError.class);
	}

	@Test
	void aTemporaryInterestMatchesUntilItExpires_DEV28() {
		UUID temp = timing.addTemporary(g.guildId, devops, "KEYWORD", "kraken", 7);
		assertThat(timing.temporary(g.guildId, devops)).singleElement().satisfies(t -> {
			assertThat(t.value()).isEqualTo("kraken");
			assertThat(t.until()).isAfter(Instant.now().plus(Duration.ofDays(6)));
		});
		assertThat(profiles.profile(g.guildId, devops).keywords()).as("settings keep only permanent keywords").doesNotContain("kraken");
		long during = post("devops", "kraken rollout starts now");
		assertThat(matched(devops, during, "kraken")).isTrue();

		jdbc.sql("update attention_rule set expires_at = now() - interval '1 minute' where rule_id = ?").param(temp).update();
		events.publishEvent(new app.attention.profile.ProfileChanged(g.guildId, devops));        // the index is rebuilt
		long after = post("devops", "kraken rollout continues");
		assertThat(matched(devops, after, "kraken")).as("expired").isFalse();
		assertThat(timing.temporary(g.guildId, devops)).as("no longer listed").isEmpty();
		assertThatThrownBy(() -> timing.addTemporary(g.guildId, devops, "KEYWORD", "x", 31)).isInstanceOf(UserError.class);
	}

	/** Rule priority: a "digest only" rule never causes a DM by itself; a critical outage or a notify setting still does. */
	@Test
	void aDigestOnlyRuleSendsItsMatchesToTheDigest_DEV28() {
		rule(backend, "Kraken digest", "kraken", CustomRule.Action.DIGEST);
		long id = post("backend", "URGENT: kraken deploy needs a decision from you right now");
		var d = decisions.latestFor(backend, id).orElseThrow();
		assertThat(d.outcome()).isNotEqualTo("IMMEDIATE");
		assertThat(d.reasons()).anyMatch(r -> r.startsWith("RULE_DIGEST_ONLY:Kraken digest"));

		long outage = post("incidents", "Production Redis is down, kraken checkout API returning 500 errors for everyone");
		assertThat(decisions.latestFor(backend, outage).orElseThrow().outcome()).as("critical wins").isEqualTo("IMMEDIATE");
	}

	@Test
	void aReminderArrivesOnceAtTheChosenTime_DEV28() {
		long id = post("backend", "@backend can you review the payments PR by Friday?");
		Instant due = reminders.set(backend, g.guildId, id, LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));
		assertThat(reminders.runDue(due.minusSeconds(60))).isZero();
		assertThat(reminders.runDue(due.plusSeconds(1))).isEqualTo(1);
		assertThat(dms.sent).filteredOn(s -> s.userId() == backend).singleElement()
				.satisfies(s -> assertThat(s.message().text()).contains("Reminder you asked for", "payments PR"));
		assertThat(reminders.runDue(due.plusSeconds(120))).as("once").isZero();
	}

	@Test
	void remindersRespectDeletionCancellationQuietModeAndQuietHours_DEV28() {
		long deleted = post("backend", "can you review the payments PR by Friday?");
		long cancelled = post("backend", "the payments review meeting is on Friday 3pm");
		long quiet = post("backend", "please check the deploy checklist tomorrow");
		LocalDateTime soon = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);
		Instant due = reminders.set(backend, g.guildId, deleted, soon);
		reminders.set(backend, g.guildId, cancelled, soon);
		ingest.onDelete(deleted);
		ingest.onEdit(new IncomingMessage(g.guildId, g.channel("backend"), null, cancelled, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1), OffsetDateTime.now(ZoneOffset.UTC), "the payments review meeting is cancelled",
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		assertThat(reminders.runDue(due.plusSeconds(1))).isZero();
		assertThat(count(jdbc, "select count(*) from reminder where status = 'CANCELLED'")).isEqualTo(2);

		// Quiet hours now: the reminder waits for their end. Quiet mode: no DM at all (it's in the inbox).
		Instant due2 = reminders.set(backend, g.guildId, quiet, LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5));
		var nowUtc = LocalDateTime.ofInstant(due2, ZoneOffset.UTC);
		jdbc.sql("update member_enrollment set quiet_start = ?::time, quiet_end = ?::time where user_id = ?")
				.params(nowUtc.minusHours(1).toLocalTime().toString(), nowUtc.plusHours(2).toLocalTime().toString(), backend).update();
		assertThat(reminders.runDue(due2.plusSeconds(1))).isZero();
		assertThat(jdbc.sql("select remind_at from reminder where message_id = ?").param(quiet).query(OffsetDateTime.class).single().toInstant())
				.as("moved to the end of quiet hours").isAfter(due2.plus(Duration.ofMinutes(100)));
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null where user_id = ?").param(backend).update();
		enrollments.setDeliveryMode(g.guildId, backend, Enrollment.DeliveryMode.QUIET);
		assertThat(reminders.runDue(due2.plus(Duration.ofHours(4)))).isZero();
		assertThat(count(jdbc, "select count(*) from reminder where message_id = ? and status = 'INBOX'", quiet)).isEqualTo(1);
		assertThat(dms.sent).filteredOn(s -> s.userId() == backend && s.message().text().contains("Reminder")).isEmpty();
	}

	@Test
	void remindersAreOnlyForTheFutureAndYourOwnItems_DEV28() {
		long id = post("backend", "can you review the payments PR by Friday?");
		assertThatThrownBy(() -> reminders.set(backend, g.guildId, id, LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)))
				.isInstanceOf(UserError.class);
		assertThatThrownBy(() -> reminders.set(backend, g.guildId, id, LocalDateTime.now(ZoneOffset.UTC).plusDays(31)))
				.isInstanceOf(UserError.class);
		assertThatThrownBy(() -> reminders.set(backend, g.guildId, 123L, LocalDateTime.now(ZoneOffset.UTC).plusHours(1)))
				.isInstanceOf(UserError.class);
		reminders.set(backend, g.guildId, id, LocalDateTime.now(ZoneOffset.UTC).plusHours(1));
		enrollments.forget(g.guildId, backend);
		assertThat(count(jdbc, "select count(*) from reminder where user_id = ?", backend)).as("forget").isZero();
	}
}
