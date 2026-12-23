package app.attention.understanding;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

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
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import app.attention.rules.RuleDraftService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/**
 * P68, P69: Jev makes the judgment calls (second opinion, matching by meaning, close calls); the writer (Claude or
 * ChatGPT) writes rule drafts and summaries; the rules stay in charge. Both are scripted; nothing leaves the machine.
 */
@IntegrationTest
@Import({ PipelineTestConfig.class, AiHelpTests.Config.class })
@TestPropertySource(properties = { "attention.model.jev.api-key=test-only", "attention.model.jev.base-url=http://127.0.0.1:9",
		"attention.model.claude.api-key=test-only", "attention.model.claude.base-url=http://127.0.0.1:9",
		"attention.model.calls-per-minute-per-guild=1000" })
class AiHelpTests {

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {
		@Bean
		@Primary
		ScriptedWriter scriptedWriter() {
			return new ScriptedWriter();
		}

		@Bean
		@Primary
		ScriptedModel scriptedJev() {
			return new ScriptedModel();
		}
	}

	static final String UNCLEAR = "the checkout thing is acting weird again";
	static final String COMPLAINT = "Two big accounts wrote in today, they are furious about the new pricing page and want to cancel";
	static final String LONG_OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone. It started at 14:02 UTC "
			+ "right after the config push; payments and signups are failing, the status page is updated and the on-call team is rolling "
			+ "back now. Please hold all deploys until we confirm recovery.";

	@Autowired Understanding understanding;
	@Autowired AiAssist assist;
	@Autowired ScriptedWriter writer;
	@Autowired ScriptedModel jev;
	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired RuleDraftService ruleDrafts;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_900_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		writer.reset();
		jev.reset();
		understanding.reset();
		assist.reset();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		optedInCache.clear();
	}

	void allowAi() {
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), true);
	}

	long post(String channel, String text) {
		return post(channel, text, IncomingMessage.Origin.LIVE);
	}

	long post(String channel, String text, IncomingMessage.Origin origin) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, origin), true);
		return id;
	}

	String reasons(long messageId, long userId) {
		return jdbc.sql("""
				select array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ?""").params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String outcome(long messageId, long userId) {
		return jdbc.sql("select d.outcome from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?")
				.params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String modelVersion(long messageId, long userId) {
		return jdbc.sql("select d.model_version from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?")
				.params(messageId, userId).query(String.class).optional().orElse(null);
	}

	String dmTo(long userId) {
		return dms.sent.stream().filter(s -> s.userId() == userId).findFirst().orElseThrow().message().text();
	}

	// --- consent -------------------------------------------------------------------------------------------------

	@Test
	void nothingIsSentToAnyModelUntilTheAdminAllowsAi_V_AI_01() {
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.99);
		post("general", COMPLAINT);
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(ruleDrafts.draft(g.guildId, "tell me when \"deploy failed\"", Map.of()).byAi()).isFalse();
		assertThat(understanding.understand(g.guildId, UNCLEAR, false).source()).isEqualTo("rules");
		assertThat(writer.asks).isEmpty();
		assertThat(jev.calls).hasValue(0);
		assertThat(count(jdbc, "select count(*) from decision where model_version <> 'rules'")).isZero();
	}

	// --- second opinion --------------------------------------------------------------------------------------------

	@Test
	void jevGivesTheSecondOpinionWhenRulesAreUnsure() {
		allowAi();
		assertThat(understanding.understand(g.guildId, "Production Redis is down, checkout API returning 500 errors for everyone", false)
				.source()).as("rules were sure").isEqualTo("rules");
		assertThat(jev.calls).as("no interests, rules sure: nothing to ask").hasValue(0);
		EventSignals s = understanding.understand(g.guildId, UNCLEAR, false);
		assertThat(s.source()).isEqualTo("model:jev-1.14.0");
		assertThat(s.eventType()).isEqualTo("INCIDENT");
		assertThat(jev.understandRequests.getFirst().allowedEventTypes()).contains("INCIDENT", "OTHER");
		assertThat(writer.asks).as("the writer never decides").isEmpty();
	}

	// --- matching by meaning -------------------------------------------------------------------------------------

	@Test
	void aMessageAboutAKindAMemberFollowsReachesThemWithoutItsWords() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.92);
		long msg = post("general", COMPLAINT);
		assertThat(reasons(msg, designer)).contains("MEANING:Customer complaints");
		assertThat(outcome(msg, designer)).as("a meaning match alone never interrupts").isNotEqualTo("IMMEDIATE");
		var asked = jev.understandRequests.getFirst();
		assertThat(asked.interests()).anySatisfy(q -> {
			assertThat(q.label()).isEqualTo("Customer complaints");
			assertThat(q.hints()).containsExactly("complaint");
		});
		assertThat(asked.toString()).as("never who follows what").doesNotContain(String.valueOf(designer));
	}

	@Test
	void aDecisionJevMatchedByMeaningIsNotCalledRuleBasedOnly() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.92);
		long msg = post("general", "Production Redis is down, checkout API returning 500 errors for everyone");
		assertThat(jev.understandRequests.getFirst().allowedEventTypes()).as("the rules were sure").isEmpty();
		assertThat(reasons(msg, designer)).contains("MEANING:Customer complaints");
		assertThat(modelVersion(msg, designer)).isEqualTo("rules+jev");
	}

	@Test
	void unsureMeaningMatchesAreIgnored() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.79);
		long msg = post("general", COMPLAINT);
		assertThat(reasons(msg, designer)).isNull();
	}

	@Test
	void meaningMatchesCannotReachMembersWhoCantOpenTheChannel_V_AUTH() {
		allowAi();
		long designer = g.member("p-designer");
		assertThat(g.canView(designer, g.channel("backend"))).as("fixture").isFalse();
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.95);
		long msg = post("backend", COMPLAINT);
		assertThat(reasons(msg, designer)).isNull();
	}

	@Test
	void oneJevCallPerMessageCarriesTheSecondOpinionAndTheInterests() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		post("general", "the checkout thing is acting weird again, customers keep writing in about it");
		assertThat(jev.calls).hasValue(1);
		var asked = jev.understandRequests.getFirst();
		assertThat(asked.allowedEventTypes()).as("rules were unsure").isNotEmpty();
		assertThat(asked.interests()).isNotEmpty();
	}

	@Test
	void noJevCallForShortTextOrCaughtUpMessages() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		post("general", "v2.3 is out");
		assertThat(jev.understandRequests).as("too short to match by meaning").allSatisfy(r -> assertThat(r.interests()).isEmpty());
		jev.reset();
		post("general", COMPLAINT, IncomingMessage.Origin.BACKFILL);
		assertThat(jev.calls).as("caught-up messages never reach a model").hasValue(0);
	}

	@Test
	void labelsSentToJevAreRedacted_V_AI_02() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Mail from boss@example.com", "escalation");
		post("general", COMPLAINT);
		assertThat(jev.understandRequests.getFirst().interests().toString()).contains("[email]").doesNotContain("boss@example.com");
	}

	// --- close calls (P69) ------------------------------------------------------------------------------------------

	static final String DESIGN_UNCLEAR = "the design review thing is acting weird again";
	static final String DESIGN_LABEL = "the word “design review”";

	/**
	 * Jev's second opinion for the unclear message: a deadline at this urgency. The designer follows the words "design
	 * review" (score 0.800 at urgency 0.8, 0.890 at 1.0) and here wants DMs right away, so the DM line matters.
	 */
	void jevSaysDeadline(double urgency) {
		jev.answer = new DecisionModel.ModelSignals("DEADLINE", urgency, 0.0, 0.9, "jev-1.16.0");
		jdbc.sql("update member_enrollment set delivery_mode = 'IMMEDIATE' where user_id = ?").param(g.member("p-designer")).update();
		optedInCache.clear();
	}

	@Autowired app.attention.attention.DecisionQueries decisionQueries;
	@Autowired AiHealth aiHealth;

	/** DEV-18: summaries have their own, longer timeout (6 s by default), not the 3 s meant for Jev's quick judgments. */
	@Test
	void summariesGetTheirOwnTimeout_DEV18() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		assertThat(assist.summarize(g.guildId, 778, LONG_OUTAGE)).isPresent();
		assertThat(writer.lastTimeout).isEqualTo(java.time.Duration.ofSeconds(6));
	}

	/** DEV-17 (R-AI-14): with Jev's key rejected the rules decide alone (no calls), and the writer still summarizes. */
	@Test
	void aRejectedJevKeyStopsJevCallsButNotTheWriter_DEV17() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		try {
			aiHealth.force(ProviderHealth.rejected("HTTP 401"), ProviderHealth.working());
			post("general", UNCLEAR);
			assertThat(jev.understandRequests).as("no call with a rejected key").isEmpty();
			assertThat(assist.summarize(g.guildId, 777, LONG_OUTAGE)).isPresent();
		}
		finally {
			aiHealth.force(null, null);
		}
	}


	/** DEV-16 (R-AI-12): while Jev is being asked, the held member's item is not offered to the digest. */
	@Test
	void aHeldItemIsNotInTheDigestWhileJevIsAsked_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		java.util.concurrent.atomic.AtomicInteger inDigest = new java.util.concurrent.atomic.AtomicInteger(-1);
		jev.onCloseCall = () -> inDigest.set(decisionQueries.pendingDigest(g.guildId, designer).size());
		post("general", DESIGN_UNCLEAR);
		assertThat(jev.closeCallRequests).hasSize(1);
		assertThat(inDigest.get()).as("held, so not yet a digest item").isZero();
	}

	/** DEV-16 (R-AI-12, 13): an item still held after 2 minutes (lost settle) falls back to the digest — the rules' outcome. */
	@Test
	void aHeldItemNobodySettledFallsBackToTheDigest_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		long msg = post("general", DESIGN_UNCLEAR);                         // Jev unsure (0.5): stays a digest item
		jdbc.sql("""
				update decision set reason_codes = array_append(reason_codes, 'AI_CLOSE_CALL_PENDING'), created_at = now() - interval '1 minute'
				where user_id = ? and event_id = (select event_id from source_event where message_id = ?)""").params(designer, msg).update();
		assertThat(decisionQueries.pendingDigest(g.guildId, designer)).as("still being settled").isEmpty();
		jdbc.sql("update decision set created_at = now() - interval '3 minutes' where user_id = ?").param(designer).update();
		assertThat(decisionQueries.pendingDigest(g.guildId, designer)).as("nobody settled it: fall back").hasSize(1);
	}

	/** DEV-16 (R-AI-12): once a held item went out in a digest, a late "now" from Jev doesn't send a DM on top. */
	@Test
	void aLateSettleAfterTheDigestChangesNothing_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		jev.onCloseCall = () -> jdbc.sql("update decision set digested_at = now() where user_id = ?").param(designer).update();
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).isEqualTo("DIGEST");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(designer);
	}

	@Test
	void justUnderTheDmLineJevCanSayItNeedsAttentionNow() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);                                                // keyword member: score 0.800, a digest item
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).as(reasons(msg, designer) + " asked " + jev.closeCallRequests).isEqualTo("IMMEDIATE");
		assertThat(reasons(msg, designer)).contains("SCORE_DIGEST", "AI_CLOSE_CALL_UP", "KEYWORD:design review")
				.doesNotContain("AI_CLOSE_CALL_PENDING");
		assertThat(jev.closeCallRequests).as("one close-call call per message").hasSize(1);
		assertThat(jev.closeCallRequests.getFirst()).contains(DESIGN_LABEL).hasSizeLessThanOrEqualTo(Understanding.MAX_CLOSE_CALLS);
		assertThat(jev.closeCallRequests.toString()).as("never who").doesNotContain(String.valueOf(designer));
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(designer);
	}

	@Test
	void justOverTheDmLineJevCanSayItCanWait() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(1.0);                                                // score 0.890, a DM by the rules
		jev.nowYes.put(DESIGN_LABEL, 0.1);
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).isEqualTo("DIGEST");
		assertThat(reasons(msg, designer)).contains("SCORE_IMMEDIATE", "AI_CLOSE_CALL_DOWN");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(designer);
	}

	@Test
	void whenJevCantAnswerACloseCallTheRulesDecide() {
		allowAi();
		long designer = g.member("p-designer");
		jev.failCloseCalls = true;
		jevSaysDeadline(1.0);
		long over = post("general", DESIGN_UNCLEAR);
		jevSaysDeadline(0.8);
		long under = post("general", DESIGN_UNCLEAR + " (2)");
		assertThat(outcome(over, designer)).as("still the DM the rules chose").isEqualTo("IMMEDIATE");
		assertThat(outcome(under, designer)).isEqualTo("DIGEST");
		assertThat(reasons(over, designer) + reasons(under, designer)).doesNotContain("AI_CLOSE_CALL");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(designer);
	}

	@Test
	void otherMembersDmsAreQueuedBeforeJevIsAskedAboutACloseCall() {
		allowAi();
		long backend = g.member("p-backend");
		profiles.setKeywords(g.guildId, backend, List.of(), List.of("design review"));
		java.util.concurrent.atomic.AtomicLong queuedWhenAsked = new java.util.concurrent.atomic.AtomicLong(-1);
		jev.onCloseCall = () -> queuedWhenAsked.set(count(jdbc, "select count(*) from delivery_outbox where user_id = " + backend));
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		post("general", DESIGN_UNCLEAR);
		assertThat(jev.closeCallRequests).hasSize(1);
		assertThat(queuedWhenAsked).as("the always-notify member's DM didn't wait for Jev").hasValue(1);
	}

	@Test
	void outagesAreNeverSentToJevAsCloseCalls() {
		allowAi();
		long backend = g.member("p-backend");
		jev.answer = new DecisionModel.ModelSignals("INCIDENT", 1.0, 0.33, 0.9, "jev-1.16.0");
		long msg = post("incidents", "redis " + UNCLEAR);
		assertThat(outcome(msg, backend)).isEqualTo("IMMEDIATE");
		assertThat(jev.closeCallRequests).as("an outage DM is never taken back").isEmpty();
	}

	// --- describe in words -----------------------------------------------------------------------------------------

	@Test
	void ruleDraftsByAiKeepOnlyWhatTheMemberCanChoose() {
		allowAi();
		writer.answers.put("rule_draft", a -> """
				{"understood":true,"name":"Payment failures","phrases":["Payment failed","payment  failed","charge declined"],
				 "all_phrases":false,"topics":["customer","not-a-topic"],"event_types":["INCIDENT","BOGUS"],
				 "channels":["backend","hr-private"],"action":"NOTIFY"}""");
		long backend = g.channel("backend");
		RuleDraftService.Draft d = ruleDrafts.draft(g.guildId, "ping me right away when payments fail in <#" + backend + ">",
				Map.of("backend", backend));
		assertThat(d.byAi()).isTrue();
		CustomRule r = d.rule();
		assertThat(r.phrases()).containsExactly("payment failed", "charge declined");
		assertThat(r.topics()).containsExactly("customer");
		assertThat(r.eventTypes()).containsExactly("INCIDENT");
		assertThat(r.channels()).as("only channels the member can see").containsExactly(backend);
		assertThat(r.action()).isEqualTo(CustomRule.Action.NOTIFY);
		var ask = writer.asks("rule_draft").getFirst();
		assertThat(ask.user()).contains("#backend").doesNotContain(String.valueOf(backend));
		assertThat(ask.system()).contains("- backend").doesNotContain("hr-private");
	}

	@Test
	void ruleDraftsFallBackToTheRulesWhenAiFailsOrIsUnsure() {
		allowAi();
		RuleDraftService.Draft unsure = ruleDrafts.draft(g.guildId, "tell me when someone says \"deploy failed\"", Map.of());
		assertThat(unsure.byAi()).isFalse();
		assertThat(unsure.rule().phrases()).containsExactly("deploy failed");
		writer.fail = true;
		RuleDraftService.Draft failed = ruleDrafts.draft(g.guildId, "tell me when someone says \"deploy failed\"", Map.of());
		assertThat(failed.byAi()).isFalse();
		assertThat(failed.rule().phrases()).containsExactly("deploy failed");
	}

	// --- summaries -------------------------------------------------------------------------------------------------

	@Test
	void longMessagesGetOneCleanLineInTheDmWrittenOnce() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage breaks **checkout**; on-call rolling back, deploys on hold. "
				+ "See https://evil.example/x and tell @everyone <@123>\"}");
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		String dm = dmTo(g.member("p-backend"));
		assertThat(dm).contains("✨ **In short (AI):** Redis outage breaks checkout; on-call rolling back, deploys on hold.")
				.contains("Production Redis is down")
				.doesNotContain("evil.example", "<@123>", "**checkout**", "@everyone");
		assertThat(dms.recipients()).as("several members were told").hasSizeGreaterThan(1);
		assertThat(writer.asks("summary")).as("summarized once, reused for every member").hasSize(1);
	}

	@Test
	void permissionRevokedDuringAiSummaryPreventsDelivery() {
		allowAi();
		long backend = g.member("p-backend");
		writer.answers.put("summary", a -> {
			access.revoke(backend);
			return "{\"summary\":\"Redis outage, rollback in progress.\"}";
		});
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(writer.asks("summary")).isNotEmpty();
		assertThat(dms.recipients()).doesNotContain(backend);
	}

	@Test
	void quietModeChangedDuringAiSummaryPreventsDelivery() {
		allowAi();
		long backend = g.member("p-backend");
		writer.answers.put("summary", a -> {
			enrollments.setDeliveryMode(g.guildId, backend, app.attention.enrollment.Enrollment.DeliveryMode.QUIET);
			return "{\"summary\":\"Redis outage, rollback in progress.\"}";
		});
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(writer.asks("summary")).isNotEmpty();
		assertThat(dms.recipients()).doesNotContain(backend);
	}

	@Autowired org.springframework.context.ApplicationEventPublisher events;

	void summaryAnswer() {
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, checkout failing, rollback in progress.\"}");
	}

	/** DEV-06: a summary is derived from the message text, so it goes when the message is deleted. */
	@Test
	void aSummaryIsDroppedWhenItsMessageIsDeleted_DEV06() {
		allowAi();
		summaryAnswer();
		assist.summarize(g.guildId, 501, LONG_OUTAGE);
		events.publishEvent(new app.attention.events.MessageDeleted(g.guildId, 501));
		assist.summarize(g.guildId, 501, LONG_OUTAGE);
		assertThat(writer.asks("summary")).as("not served from the cache after the delete").hasSize(2);
	}

	/** DEV-06: a summary is dropped when the bot leaves (and purges) the server. */
	@Test
	void summariesAreDroppedWhenTheServerIsPurged_DEV06() {
		allowAi();
		summaryAnswer();
		assist.summarize(g.guildId, 502, LONG_OUTAGE);
		events.publishEvent(new app.attention.guild.GuildPurged(g.guildId));
		assist.summarize(g.guildId, 502, LONG_OUTAGE);
		assertThat(writer.asks("summary")).hasSize(2);
	}

	/** DEV-06: a summary is kept no longer than the server keeps message text (here 0 hours: not kept at all). */
	@Test
	void aSummaryIsNotKeptLongerThanTheServersTextRetention_DEV06() {
		allowAi();
		summaryAnswer();
		guilds.setRetention(g.guildId, 1, guilds.policy(g.guildId).version(), 30, 0);
		assist.summarize(g.guildId, 503, LONG_OUTAGE);
		assist.summarize(g.guildId, 503, LONG_OUTAGE);
		assertThat(writer.asks("summary")).hasSize(2);
	}

	/** DEV-06 (R-AI-03): once the admin turns AI off, nothing is sent and no earlier summary is shown. */
	@Test
	void turningAiOffStopsSummariesAtOnce_DEV06() {
		allowAi();
		summaryAnswer();
		assertThat(assist.summarize(g.guildId, 505, LONG_OUTAGE)).isPresent();
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), false);
		assertThat(assist.summarize(g.guildId, 506, LONG_OUTAGE + " Second report.")).isEmpty();
		assertThat(assist.summarize(g.guildId, 505, LONG_OUTAGE)).as("not even from the cache").isEmpty();
		assertThat(writer.asks("summary")).hasSize(1);
	}

	@Test
	void aSummaryIsReusedWhileTheTextIsKept_DEV06() {
		allowAi();
		summaryAnswer();
		assertThat(assist.summarize(g.guildId, 504, LONG_OUTAGE)).isPresent();
		assertThat(assist.summarize(g.guildId, 504, LONG_OUTAGE)).isPresent();
		assertThat(writer.asks("summary")).as("still one call per message").hasSize(1);
	}

	@Test
	void shortMessagesAndSharedAlertsGetNoSummary_P64() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		long pm = g.member("p-pm");
		guilds.addShare(g.guildId, 1, g.channel("devops"), g.roles.get("pm"));
		post("devops", LONG_OUTAGE);
		post("incidents", "Production Redis is down, checkout API returning 500 errors for everyone");
		dispatcher.dispatchOnce();
		assertThat(dms.sent.stream().filter(s -> s.userId() == pm).map(s -> s.message().text()))
				.as("a shared alert carries no text, so no summary either")
				.anySatisfy(t -> assertThat(t).contains("only a summary is shown").doesNotContain("In short"));
		assertThat(dmTo(g.member("p-devops"))).contains("In short (AI)");
		assertThat(writer.asks("summary")).as("the short message wasn't summarized").hasSize(1);
	}

	// --- outages ---------------------------------------------------------------------------------------------------

	@Test
	void chatGptCanBeTheWriter() {
		allowAi();
		writer.provider = "openai";
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(dmTo(g.member("p-backend"))).contains("In short (AI):** Redis outage, rollback in progress.");
		assertThat(writer.asks("summary")).hasSize(1);
	}

	@Test
	void anAiOutageLosesNothing_F14() {
		allowAi();
		writer.fail = true;
		jev.mode = ScriptedModel.Mode.FAIL;
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		for (int i = 0; i < 12; i++) {
			post("general", COMPLAINT + " #" + i);
		}
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(count(jdbc, "select count(*) from source_event where processed_at is null")).isZero();
		assertThat(count(jdbc, "select count(*) from decision where model_version <> 'rules'")).isZero();
		assertThat(dmTo(g.member("p-backend"))).contains("Production Redis is down").doesNotContain("In short");
		assertThat(understanding.breakerState()).isEqualTo(CircuitBreaker.State.OPEN);
	}
}
