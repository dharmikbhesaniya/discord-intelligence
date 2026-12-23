package app.attention.inbox;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.delivery.Dispatcher;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.ComponentSigner;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** M6: digest, inbox, explanations, feedback, edits/deletes after a decision, forget, server removal, retention. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class LifecycleTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String RELEASE = "v2.3 is live! Release notes in the changelog";

	@Autowired IngestService ingest;
	@Autowired org.springframework.context.ApplicationContext context;
	@Autowired Dispatcher dispatcher;
	@Autowired DigestService digests;
	@Autowired InboxService inbox;
	@Autowired FeedbackService feedback;
	@Autowired DecisionQueries decisions;
	@Autowired ComponentSigner signer;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;
	@Autowired app.attention.profile.TopicCatalog topics;

	long nextId = 7_000_000;
	long backend, devops, pm;

	@BeforeEach
	void setUp() {
		TestData.reset(jdbc, optedInCache, access, dms, dispatcher);
		feedback.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		backend = g.member("p-backend");
		devops = g.member("p-devops");
		pm = g.member("p-pm");
	}

	IncomingMessage msg(long id, String channel, String author, String text, OffsetDateTime editedAt) {
		return new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(5), editedAt, text, List.of(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.LIVE);
	}

	long post(String channel, String author, String text) {
		long id = nextId++;
		ingest.onCreate(msg(id, channel, author, text, null), true);
		return id;
	}

	void edit(long id, String channel, String author, String text) {
		ingest.onEdit(msg(id, channel, author, text, OffsetDateTime.now(ZoneOffset.UTC)), true);
	}

	DecisionView decision(long user, long messageId) {
		return decisions.latestFor(user, messageId).orElseThrow();
	}

	// ------------------------------------------------------------------ digest (F9)

	@Test
	void digestArrivesOnceAtTheChosenLocalTime_F9() {
		onlyPmDigests();
		long msg = post("announcements", "p-backend", RELEASE);
		assertThat(decision(pm, msg).outcome()).isEqualTo("DIGEST");
		Instant today1600 = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);

		assertThat(digests.runDue(today1600.minusSeconds(3600))).as("before 16:00").isZero();
		assertThat(digests.runDue(today1600)).isEqualTo(1);
		assertThat(dms.sent).singleElement().satisfies(s -> {
			assertThat(s.userId()).isEqualTo(pm);
			assertThat(s.message().text()).contains("Your daily digest", "v2.3 is live");
		});
		assertThat(digests.runDue(today1600.plusSeconds(600))).as("once per day").isZero();
		assertThat(decisions.pendingDigest(g.guildId, pm)).isEmpty();
	}

	@Test
	void digestSkipsDeletedAndNoLongerVisibleItems() {
		onlyPmDigests();
		long deleted = post("announcements", "p-backend", RELEASE);
		post("announcements", "p-backend", "v2.4 is live! Release notes in the changelog");
		ingest.onDelete(deleted);
		access.revoke(pm);
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).as("nothing left to show").isZero();
		assertThat(dms.sent).isEmpty();
		assertThat(decisions.pendingDigest(g.guildId, pm)).as("hidden items are dropped").isEmpty();
	}

	@Test
	void digestDoesNotSendWhenGuildDisallowsDm() {
		onlyPmDigests();
		long msg = post("announcements", "p-backend", RELEASE);
		assertThat(decision(pm, msg).outcome()).isEqualTo("DIGEST");
		jdbc.sql("update guild_policy set allow_dm = false where guild_id = ?").param(g.guildId).update();
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).isZero();
		assertThat(dms.sent).isEmpty();
	}

	/** DEV-20 (R-DEL-04): every digest fits one Discord message; whatever doesn't fit is counted and waits in the inbox. */
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(ints = { 1, 8, 15, 16 })
	void aDigestOfAnySizeFitsOneDiscordMessage_DEV20(int items) {
		onlyPmDigests();
		for (int i = 0; i < items; i++) {
			post("announcements", "p-backend", "v2.%d is live! Release notes in the changelog: faster search, a new export button, the login loop fixed and dark mode tweaks"
					.formatted(10 + i));
		}
		assertThat(decisions.pendingDigest(g.guildId, pm)).as("fixture: one digest item per message").hasSize(items);
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).isEqualTo(1);
		String text = dms.sent.getFirst().message().text();
		assertThat(text.length()).isLessThanOrEqualTo(2000);
		assertThat(text).contains("(" + items + ")");
		int shown = (int) text.lines().filter(l -> l.startsWith("• ")).count();
		int more = text.lines().filter(l -> l.startsWith("…and ")).map(l -> Integer.parseInt(l.split(" ")[1])).findFirst().orElse(0);
		assertThat(shown + more).as("every item is shown or counted").isEqualTo(items);
		assertThat(shown).as("each shown item links to its own message").isEqualTo((int) text.lines().filter(l -> l.contains("[open](https://discord.com/channels/")).count());
		assertThat(inbox.page(g.guildId, pm, 0).size() + inbox.page(g.guildId, pm, 1).size()).as("all of them are in the inbox").isEqualTo(Math.min(items, 16));
		assertThat(digests.runDue(at.plusSeconds(60))).as("once per day").isZero();
	}

	/** DEV-20 (R-DEL-05): member text in a digest or inbox line can't become a disguised link or a ping. */
	@Test
	void digestAndInboxLinesCantCarryAFakeLink_DEV20() {
		onlyPmDigests();
		post("announcements", "p-backend", "v2.3 is live! [Release notes](https://evil.example/phish) @everyone");
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).isEqualTo(1);
		String text = dms.sent.getFirst().message().text();
		assertThat(text).doesNotContain("](https://evil.example").doesNotContain("@everyone").contains("evil.example");
		assertThat(InboxService.line(inbox.page(g.guildId, pm, 0).getFirst())).doesNotContain("](https://evil.example");
	}

	/** DEV-20: one member's digest failing (an unexpected error) doesn't stop the others' digests. */
	@Test
	void oneFailingDigestDoesntStopTheOthers_DEV20() {
		post("announcements", "p-backend", RELEASE);
		long other = g.members.values().stream().filter(u -> u != pm && !decisions.pendingDigest(g.guildId, u).isEmpty()).findFirst()
				.orElseThrow(() -> new AssertionError("fixture: someone besides the PM gets the release in their digest"));
		assertThat(decisions.pendingDigest(g.guildId, pm)).isNotEmpty();
		jdbc.sql("update member_enrollment set last_digest_on = current_date + 1 where user_id not in (?, ?)").params(pm, other).update();
		jdbc.sql("update member_enrollment set digest_time = '16:00', timezone = 'UTC' where user_id in (?, ?)").params(pm, other).update();
		dms.failNextWith(new IllegalStateException("boom"));
		Instant at = LocalDate.now(ZoneOffset.UTC).atTime(16, 5).toInstant(ZoneOffset.UTC);
		assertThat(digests.runDue(at)).as("the other member still gets theirs").isEqualTo(1);
		assertThat(dms.sent).hasSize(1);
	}

	/** Other personas' digests are marked as already sent today, so these tests look at the PM's digest only. */
	void onlyPmDigests() {
		jdbc.sql("update member_enrollment set last_digest_on = current_date + 1 where user_id <> ?").param(pm).update();
	}

	// ------------------------------------------------------------------ inbox and why (F10)

	@Test
	void inboxShowsRecentItemsAndRechecksAccess_V_AUTH_08() {
		post("incidents", "m-engineer-paused", OUTAGE);
		post("announcements", "p-backend", RELEASE);
		assertThat(inbox.page(g.guildId, pm, 0)).hasSize(2);
		assertThat(InboxService.line(inbox.page(g.guildId, pm, 0).get(0))).contains("[open](https://discord.com/channels/");
		access.revoke(pm);
		assertThat(inbox.page(g.guildId, pm, 0)).isEmpty();
	}

	@Test
	void explanationSaysWhatMatchedAndWhy() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		String why = Explanations.explain(decision(backend, msg));
		assertThat(why).contains("notified right away", "topic **redis**", "you follow **Incidents & outages**", "Score ", "policy v2",
				"rule-based, no AI model");
	}

	@Test
	void messageLinksAreParsed() {
		assertThat(WhyCommand.messageId("https://discord.com/channels/1/2/345")).isEqualTo(345L);
		assertThat(WhyCommand.messageId("see https://discordapp.com/channels/1/2/9 please")).isEqualTo(9L);
		assertThatThrownBy(() -> WhyCommand.messageId("hello")).isInstanceOf(UserError.class);
	}

	// ------------------------------------------------------------------ feedback (F8)

	@Test
	void feedbackOnlySuggestsAndChangesNothingUntilApplied_V_FB_03() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		DecisionView d = decision(backend, msg);
		feedback.record(d, false, FeedbackService.Reason.WRONG_TOPIC);
		var suggestion = feedback.suggest(d, FeedbackService.Reason.WRONG_TOPIC).orElseThrow();
		assertThat(suggestion.description()).contains("Mute the topic **");
		assertThat(profiles.profile(g.guildId, backend).mutedTopics()).as("nothing changed yet").isEmpty();

		feedback.apply(d, FeedbackService.Reason.WRONG_TOPIC);
		assertThat(profiles.profile(g.guildId, backend).mutedTopics()).hasSize(1);
		assertThat(count(jdbc, "select count(*) from feedback where suggestion_applied")).isEqualTo(1);
		assertThat(count(jdbc, "select count(*) from audit_log where action = 'FEEDBACK_SUGGESTION_APPLIED'")).isEqualTo(1);
	}

	/** DEV-15 (R-RULE-17): "wrong kind or urgency" is recorded for tuning and changes nothing. */
	@Test
	void wrongKindOrUrgencyIsRecordedAndChangesNothing_DEV15() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		DecisionView d = decision(backend, msg);
		var before = profiles.profile(g.guildId, backend);
		FeedbackService.Reason wrong = FeedbackService.Reason.valueOf("WRONG_CLASSIFICATION");
		assertThat(wrong.label).isEqualTo("Wrong kind or urgency");
		feedback.record(d, false, wrong);
		assertThat(feedback.suggest(d, wrong)).isEmpty();
		assertThat(feedback.counts(g.guildId)).containsEntry("NOT_USEFUL:WRONG_CLASSIFICATION", 1L);
		assertThat(profiles.profile(g.guildId, backend)).isEqualTo(before);
	}

	/** DEV-15 (R-RULE-16): an applied suggestion can be undone, exactly, once; other settings stay as they are. */
	@Test
	void anAppliedSuggestionCanBeUndone_DEV15() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		DecisionView d = decision(backend, msg);
		var before = profiles.profile(g.guildId, backend);
		feedback.record(d, false, FeedbackService.Reason.WRONG_TOPIC);
		String applied = feedback.apply(d, FeedbackService.Reason.WRONG_TOPIC).orElseThrow();
		String topic = applied.replaceAll(".*\\*\\*(.+)\\*\\*.*", "$1");
		assertThat(profiles.profile(g.guildId, backend).mutedTopics()).containsExactly(topic);
		profiles.setKeywords(g.guildId, backend, List.of("billing"), before.alwaysKeywords());     // changed meanwhile: must survive the undo

		assertThat(feedback.undo(d)).hasValueSatisfying(u -> assertThat(u).contains(topic));
		var after = profiles.profile(g.guildId, backend);
		assertThat(after.mutedTopics()).isEqualTo(before.mutedTopics());
		assertThat(after.topics()).isEqualTo(before.topics());
		assertThat(after.keywords()).containsExactly("billing");
		assertThat(count(jdbc, "select count(*) from feedback where suggestion_applied")).isZero();
		assertThat(count(jdbc, "select count(*) from audit_log where action = 'FEEDBACK_SUGGESTION_UNDONE'")).isEqualTo(1);
		assertThat(feedback.undo(d)).as("nothing left to undo").isEmpty();
	}

	/** DEV-15: other suggestions undo exactly too (lower limit; not important, here an important channel). */
	@Test
	void limitAndKindSuggestionsUndoToo_DEV15() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		DecisionView d = decision(devops, msg);
		int cap = enrollments.find(g.guildId, devops).orElseThrow().hourlyCap();
		feedback.record(d, false, FeedbackService.Reason.TOO_FREQUENT);
		feedback.apply(d, FeedbackService.Reason.TOO_FREQUENT);
		assertThat(feedback.undo(d)).isPresent();
		assertThat(enrollments.find(g.guildId, devops).orElseThrow().hourlyCap()).isEqualTo(cap);

		var before = profiles.profile(g.guildId, devops);
		feedback.record(d, false, FeedbackService.Reason.NOT_IMPORTANT);
		String applied = feedback.apply(d, FeedbackService.Reason.NOT_IMPORTANT).orElseThrow();
		assertThat(profiles.profile(g.guildId, devops)).as(applied).isNotEqualTo(before);
		assertThat(feedback.undo(d)).isPresent();
		assertThat(profiles.profile(g.guildId, devops)).as("exactly as before: " + applied).isEqualTo(before);
	}

	@Test
	void latestVerdictWinsAndTooFrequentHalvesTheLimit_V_FB_02() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		DecisionView d = decision(devops, msg);
		feedback.record(d, true, null);
		feedback.record(d, false, FeedbackService.Reason.TOO_FREQUENT);
		assertThat(jdbc.sql("select verdict || ':' || reason from feedback").query(String.class).single()).isEqualTo("NOT_USEFUL:TOO_FREQUENT");
		feedback.apply(d, FeedbackService.Reason.TOO_FREQUENT);
		assertThat(enrollments.find(g.guildId, devops).orElseThrow().hourlyCap()).isEqualTo(5);
		assertThat(feedback.counts(g.guildId)).containsEntry("NOT_USEFUL:TOO_FREQUENT", 1L);
	}

	@Test
	void feedbackIsRateLimited_V_FB_04() {
		DecisionView d = decision(backend, post("incidents", "m-engineer-paused", OUTAGE));
		for (int i = 0; i < FeedbackService.MAX_PER_MINUTE; i++) {
			feedback.record(d, true, null);
		}
		assertThatThrownBy(() -> feedback.record(d, true, null)).isInstanceOf(UserError.class);
	}

	@Test
	void buttonSignaturesAreBoundToTheMemberAndDecision_V_DLV_08() {
		String id = UUID.randomUUID().toString();
		String sig = signer.sign("useful", id, backend);
		assertThat(signer.verify("useful", id, backend, sig)).isTrue();
		assertThat(signer.verify("useful", id, devops, sig)).as("other member").isFalse();
		assertThat(signer.verify("notuseful", id, backend, sig)).as("other action").isFalse();
		assertThat(signer.verify("useful", UUID.randomUUID().toString(), backend, sig)).as("other decision").isFalse();
		assertThat(signer.verify("useful", id, backend, "garbage!")).isFalse();
		assertThat(app.attention.delivery.FeedbackIds.of("apply_NOT_IMPORTANT", id, backend, signer).length()).isLessThanOrEqualTo(100);
	}

	@Test
	void dmsCarryWorkingFeedbackButtons() {
		post("incidents", "m-engineer-paused", OUTAGE);
		dispatcher.dispatchOnce();
		var actions = dms.sent.get(0).message().actions();
		assertThat(actions).extracting(a -> a.label()).containsExactly("Useful", "Not useful", "Why?");
		var parsed = app.attention.discordadapter.CustomId.parse(actions.get(0).customId());
		assertThat(signer.verify(parsed.action(), parsed.arg(0), dms.sent.get(0).userId(), parsed.arg(1))).isTrue();
	}

	/** DEV-23 (R-UI-02): a DM cancelled before sending (the member paused) isn't explained as "notified right away". */
	@Test
	void whySaysADmWasNotSentWhenItWasCancelled_DEV23() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		assertThat(decision(backend, msg).outcome()).isEqualTo("IMMEDIATE");
		enrollments.pause(g.guildId, backend);
		dispatcher.dispatchOnce();
		enrollments.resume(g.guildId, backend);
		assertThat(inbox.explain(decision(backend, msg))).contains("a DM was planned but not sent", "you had paused or left")
				.doesNotContain("(notified right away)");
		assertThat(inbox.explain(decision(devops, msg))).as("others got theirs").contains("(notified right away)");
	}

	// ------------------------------------------------------------------ edits and deletes (F5, F6)

	@Test
	void editBeforeSendingReplacesTheDm_F5() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		edit(msg, "incidents", "m-engineer-paused", OUTAGE + " — rollback in progress");
		assertThat(count(jdbc, "select count(*) from delivery_outbox where last_error = 'SUPERSEDED'")).isEqualTo(3);
		dispatcher.dispatchOnce();
		// Backend and DevOps get exactly one DM, with the edited text (their first one was replaced, not lost).
		assertThat(dms.recipients()).contains(backend, devops).doesNotHaveDuplicates();
		assertThat(dms.sent).allSatisfy(s -> assertThat(s.message().text()).contains("rollback in progress"));
	}

	@Test
	void editAfterSendingWithoutEscalationOnlyUpdatesTheInbox() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		dispatcher.dispatchOnce();
		dms.reset();
		dispatcher.clearRateLimits();
		edit(msg, "incidents", "m-engineer-paused", OUTAGE + " (typo fixed)");
		dispatcher.dispatchOnce();
		assertThat(dms.sent).isEmpty();
		assertThat(decision(backend, msg).reasons()).contains("EDIT_ALREADY_NOTIFIED");
	}

	@Test
	void editThatEscalatesSendsOneUpdate() {
		long msg = post("devops", "p-backend", "fyi sev1 drill next week");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).containsExactly(devops);
		dms.reset();
		dispatcher.clearRateLimits();
		edit(msg, "devops", "p-backend", "sev1: redis is down, outage right now");
		dispatcher.dispatchOnce();
		// DevOps was notified about the drill and gets one "Updated:" DM; backend (redis + follows incidents) gets a normal
		// first DM about the now-critical incident.
		assertThat(dms.sent.stream().filter(s -> s.userId() == devops).toList()).singleElement()
				.satisfies(s -> assertThat(s.message().text()).startsWith("**Updated:**"));
		assertThat(dms.sent.stream().filter(s -> s.userId() != devops).map(s -> s.message().text()))
				.allSatisfy(t -> assertThat(t).doesNotStartWith("**Updated:**"));
	}

	@Test
	void deleteCancelsPendingDmsImmediately_F6() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		ingest.onDelete(msg);
		assertThat(count(jdbc, "select count(*) from delivery_outbox where status = 'CANCELLED' and last_error = 'SOURCE_DELETED'"))
				.as("cancelled without waiting for the dispatcher").isEqualTo(3);
	}

	// ------------------------------------------------------------------ data deletion (F12, F13, retention)

	@Test
	void forgetAlsoDeletesDecisionsDeliveriesAndFeedback_V_PRIV_03() {
		long msg = post("incidents", "m-engineer-paused", OUTAGE);
		feedback.record(decision(backend, msg), true, null);
		enrollments.forget(g.guildId, backend);
		for (String table : List.of("decision", "delivery_outbox", "feedback", "member_enrollment", "attention_rule")) {
			assertThat(count(jdbc, "select count(*) from " + table + " where user_id = ?", backend)).as(table).isZero();
		}
		assertThat(count(jdbc, "select count(*) from decision where user_id = ?", devops)).as("others untouched").isEqualTo(1);
	}

	@Test
	void removedServerIsPurgedCompletelyAfterRetention_acceptance7() {
		post("incidents", "m-engineer-paused", OUTAGE);
		feedback.record(decision(backend, nextId - 1), true, null);
		topics.put(g.guildId, 1, "qa", "staging");
		guilds.addShare(g.guildId, 1, g.channel("devops"), 42);
		guilds.setRetention(g.guildId, 1, guilds.policy(g.guildId).version(), 0, 24);
		guilds.removed(g.guildId);

		assertThat(guilds.purgeRemoved()).containsExactly(g.guildId);
		for (String table : List.of("guild", "guild_policy", "guild_channel_policy", "member_enrollment", "attention_rule", "source_event",
				"event_cluster", "decision", "delivery_outbox", "feedback", "audit_log", "guild_topic", "guild_alert_share")) {
			assertThat(count(jdbc, "select count(*) from " + table)).as(table).isZero();
		}
		assertThat(optedInCache.of(g.guildId)).isEmpty();
	}

	@Test
	void removedServerIsKeptUntilRetentionEnds() {
		guilds.removed(g.guildId);
		assertThat(guilds.purgeRemoved()).as("30 days by default").isEmpty();
		assertThat(count(jdbc, "select count(*) from guild")).isEqualTo(1);
	}

	@Test
	void oldMessagesAndTheirDecisionsExpire() {
		long old = post("incidents", "m-engineer-paused", OUTAGE);
		long fresh = post("announcements", "p-backend", RELEASE);
		jdbc.sql("update source_event set received_at = now() - interval '31 days' where message_id = ?").param(old).update();
		assertThat(guilds.activePolicies()).hasSize(1);
		int deleted = new app.attention.events.RetentionProbe(context).deleteOlderThan(g.guildId, 30);
		assertThat(deleted).isEqualTo(1);
		assertThat(count(jdbc, "select count(*) from decision d join source_event s using (event_id) where s.message_id = ?", old)).isZero();
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ?", fresh)).isEqualTo(1);
	}
}
