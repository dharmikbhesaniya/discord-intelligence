package app.attention.attention;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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

/** Conversation context: replies and threads join their incident, cross-posts are one event, and a crowd confirms. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class ConversationContextTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";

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

	long nextMessageId = 9_900_000;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();   // independent of the clock
		optedInCache.clear();
	}

	long post(String channel, String author, String text, Long threadId, Long replyTo) {
		long id = nextMessageId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), threadId, id, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, replyTo, 0, 0, 0,
				IncomingMessage.Origin.LIVE), true);
		return id;
	}

	UUID clusterOf(long messageId) {
		return jdbc.sql("select cluster_id from source_event where message_id = ? order by revision desc limit 1").param(messageId)
				.query(UUID.class).single();
	}

	Map<String, String> decisions(long messageId) {
		return jdbc.sql("""
				select d.user_id, d.outcome || ' ' || array_to_string(d.reason_codes, ',') from decision d join source_event s using (event_id)
				where s.message_id = ?""").param(messageId).query((rs, i) -> Map.entry(name(rs.getLong(1)), rs.getString(2))).list().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	String name(long id) {
		return g.members.entrySet().stream().filter(e -> e.getValue() == id).findFirst().orElseThrow().getKey();
	}

	@Test
	void aFixPostedInTheIncidentsThreadResolvesItBeforeTheDmLeaves() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		long fix = post("incidents", "p-devops", "fixed, we rolled back the bad config", incident, null);
		assertThat(clusterOf(fix)).isEqualTo(clusterOf(incident));
		assertThat(jdbc.sql("select state from event_cluster where cluster_id = ?").param(clusterOf(incident)).query(String.class).single())
				.isEqualTo("RESOLVED");

		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(g.member("p-backend"));
		assertThat(count(jdbc, "select count(*) from delivery_outbox where last_error = 'RESOLVED_BEFORE_SEND'")).isPositive();
	}

	@Test
	void chatterInTheThreadJoinsTheIncidentAndNotifiesNobodyAgain() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		dispatcher.dispatchOnce();
		int dmsBefore = dms.sent.size();
		assertThat(dmsBefore).isPositive();

		long chatter = post("incidents", "p-pm", "same here", null, incident);
		assertThat(clusterOf(chatter)).isEqualTo(clusterOf(incident));
		assertThat(decisions(chatter).values()).noneMatch(o -> o.startsWith("IMMEDIATE"));
		dispatcher.dispatchOnce();
		assertThat(dms.sent).hasSize(dmsBefore);
	}

	@Test
	void aNewIncidentPostedAsAReplyStillGetsItsOwnAlert() {
		long release = post("announcements", "p-pm", "v2.4 release notes are in the doc", null, null);
		long outage = post("announcements", "m-engineer-paused", OUTAGE, null, release);
		assertThat(clusterOf(outage)).isNotEqualTo(clusterOf(release));
		assertThat(decisions(outage).get("p-backend")).startsWith("IMMEDIATE");
	}

	@Test
	void theSameAlertCrossPostedInTwoChannelsIsOneEvent() {
		long first = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		long copy = post("backend", "m-engineer-paused", OUTAGE, null, null);
		assertThat(clusterOf(copy)).isEqualTo(clusterOf(first));
		assertThat(decisions(first).get("p-backend")).startsWith("IMMEDIATE");
		assertThat(decisions(copy).get("p-backend")).as("already being told about it").doesNotStartWith("IMMEDIATE")
				.contains("COOLDOWN_MERGED");
	}

	@Test
	void threePeopleConfirmingASuspectedIncidentMakeItAnAlert() {
		long question = post("incidents", "m-engineer-paused", "is checkout failing for anyone else?", null, null);
		assertThat(decisions(question).values()).as("a question alone is only a suspicion").noneMatch(o -> o.startsWith("IMMEDIATE"));

		long second = post("incidents", "p-moderator", "same here", null, question);
		assertThat(decisions(second).values()).noneMatch(o -> o.startsWith("IMMEDIATE"));

		long third = post("incidents", "p-pm", "me too", null, question);
		Map<String, String> confirmed = decisions(third);
		assertThat(confirmed.get("p-backend")).startsWith("IMMEDIATE").contains("CORROBORATED:3");
		assertThat(confirmed.get("p-devops")).startsWith("IMMEDIATE");
		assertThat(confirmed).as("people already in the conversation aren't pushed").doesNotContainKeys("p-pm", "p-moderator");

		dispatcher.dispatchOnce();
		var dm = dms.sent.stream().filter(s -> s.userId() == g.member("p-backend")).findFirst().orElseThrow().message();
		assertThat(dm.text()).contains("3 people reported this in the last 30 minutes");
	}

	/**
	 * DEV-03: an incident that started in a private channel and was cross-posted to a public one. Confirmations in the
	 * public channel must be judged on public messages only: a private-only word ("design review", p-designer's keyword)
	 * must not match anyone, and its topics must not show up as reasons.
	 */
	@Test
	void privateRootWordsNeverReachAPublicConfirmation_DEV03() {
		post("leads-private", "m-engineer-paused", "is checkout failing for anyone else? the design review board is affected", null, null);
		post("leads-private", "m-engineer-paused", "is the checkout api failing for anyone else right now?", null, null);
		long copy = post("general", "p-backend", "is the checkout api failing for anyone else right now?", null, null);
		post("general", "p-moderator", "same here", null, copy);
		long third = post("general", "p-pm", "me too", null, copy);

		Map<String, String> out = decisions(third);
		assertThat(out.values()).as("still confirmed by the three people in the public channel").anyMatch(o -> o.contains("CORROBORATED:3"));
		assertThat(out.values()).as("no reason taken from the private first report").noneMatch(o -> o.contains("design review"));
		assertThat(out).as("p-designer only matched the private words").doesNotContainKey("p-designer");
	}

	/** DEV-03: replies in the private channel don't count towards "N people reported this" in the public channel. */
	@Test
	void privateRepliesDontConfirmAPublicCopy_DEV03() {
		long root = post("leads-private", "m-engineer-paused", "is the checkout api failing for anyone else right now?", null, null);
		post("leads-private", "p-pm", "same here", null, root);
		long copy = post("general", "p-backend", "is the checkout api failing for anyone else right now?", null, null);
		long reply = post("general", "p-moderator", "same here", null, copy);

		assertThat(decisions(reply).values()).as("only two people in the public channel")
				.noneMatch(o -> o.startsWith("IMMEDIATE") || o.contains("CORROBORATED"));
	}

	String stateOf(long messageId) {
		return jdbc.sql("select state from event_cluster where cluster_id = ?").param(clusterOf(messageId)).query(String.class).single();
	}

	/** DEV-08: "not fixed" leaves the incident open and its pending alerts go out. */
	@Test
	void notFixedLeavesTheIncidentOpen_DEV08() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		post("incidents", "p-devops", "Redis is not fixed, still seeing 500s", null, incident);
		assertThat(stateOf(incident)).isNotEqualTo("RESOLVED");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(g.member("p-backend"));
	}

	/** DEV-08: after a resolution, small talk doesn't reopen the incident; only fresh evidence of the problem does. */
	@Test
	void chatterAfterAResolutionDoesntReopenIt_DEV08() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		post("incidents", "p-devops", "fixed, we rolled back the bad config", null, incident);
		assertThat(stateOf(incident)).isEqualTo("RESOLVED");
		post("incidents", "p-pm", "great, thanks team!", null, incident);
		assertThat(stateOf(incident)).as("thanks is not evidence").isEqualTo("RESOLVED");
		post("incidents", "p-moderator", "Redis down again, 500 errors for everyone", null, incident);
		assertThat(stateOf(incident)).as("fresh evidence reopens").isEqualTo("ESCALATED");
	}

	void edit(long messageId, String channel, String author, String text) {
		ingest.onEdit(new IncomingMessage(g.guildId, g.channel(channel), null, messageId, g.member(author), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1), OffsetDateTime.now(ZoneOffset.UTC), text, List.of(), List.of(), false, null,
				0, 0, 0, IncomingMessage.Origin.LIVE), true);
	}

	/** DEV-09 (R-CTX-10): two different outages in one channel are two incidents; fixing one doesn't close the other. */
	@Test
	void twoOutagesInOneChannelStaySeparate_DEV09() {
		long redis = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		long payments = post("incidents", "m-engineer-paused", "Payment gateway is down, card payments failing for all customers", null, null);
		assertThat(clusterOf(payments)).isNotEqualTo(clusterOf(redis));
		post("incidents", "p-devops", "fixed, we rolled back the bad config", null, redis);
		assertThat(stateOf(redis)).isEqualTo("RESOLVED");
		assertThat(stateOf(payments)).as("the payment outage is still open").isNotEqualTo("RESOLVED");
	}

	/** DEV-09 (R-CTX-12): the same alert wording about different services stays two incidents. */
	@Test
	void templatedOutagesForDifferentServicesStaySeparate_DEV09() {
		long orders = post("incidents", "m-engineer-paused", "ALERT: orders-api is down in eu-west-1, 500 errors for everyone", null, null);
		long billing = post("incidents", "m-engineer-paused", "ALERT: billing-api is down in us-east-1, 500 errors for everyone", null, null);
		assertThat(clusterOf(billing)).isNotEqualTo(clusterOf(orders));
	}

	/** DEV-09: a follow-up about the same outage, without replying, still joins it (one DM per event). */
	@Test
	void aFollowUpAboutTheSameOutageStillJoins_DEV09() {
		long first = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		long more = post("incidents", "p-devops", "Redis is down for us too, checkout returning 500 errors", null, null);
		assertThat(clusterOf(more)).isEqualTo(clusterOf(first));
		long vague = post("incidents", "p-pm", "everything is down!! 500s everywhere", null, null);
		assertThat(clusterOf(vague)).as("no service named: the latest open incident").isEqualTo(clusterOf(first));
	}

	/** DEV-09 (R-CTX-14): "works for me" is not a confirmation. */
	@Test
	void denialsDontConfirmASuspectedIncident_DEV09() {
		long question = post("incidents", "m-engineer-paused", "is checkout failing for anyone else?", null, null);
		post("incidents", "p-moderator", "works for me", null, question);
		long third = post("incidents", "p-pm", "fine here, no issues", null, question);
		assertThat(decisions(third).values()).noneMatch(o -> o.startsWith("IMMEDIATE") || o.contains("CORROBORATED"));
	}

	/** DEV-09 (R-CTX-13): one person replying twice counts once. */
	@Test
	void oneReplierCountsOnce_DEV09() {
		long question = post("incidents", "m-engineer-paused", "is checkout failing for anyone else?", null, null);
		post("incidents", "p-moderator", "same here", null, question);
		long again = post("incidents", "p-moderator", "same here, still failing", null, question);
		assertThat(decisions(again).values()).noneMatch(o -> o.contains("CORROBORATED"));
	}

	/** DEV-09 (R-CTX-15): a report posted before the fix but processed after it (caught up after downtime) doesn't reopen. */
	@Test
	void anOlderReportCaughtUpAfterTheFixDoesntReopen_DEV09() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		post("incidents", "p-devops", "fixed, we rolled back the bad config", null, incident);
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, nextMessageId++, g.member("p-pm"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(5), null, "Redis is down for us too, checkout returning 500 errors", List.of(),
				List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.BACKFILL), true);
		assertThat(stateOf(incident)).isEqualTo("RESOLVED");
	}

	/** DEV-09 (R-CTX-15): editing the original report after the fix is not fresh evidence; the incident stays resolved. */
	@Test
	void anEditAfterTheFixDoesntReopen_DEV09() {
		long incident = post("incidents", "m-engineer-paused", OUTAGE, null, null);
		post("incidents", "p-devops", "fixed, we rolled back the bad config", null, incident);
		assertThat(stateOf(incident)).isEqualTo("RESOLVED");
		edit(incident, "incidents", "m-engineer-paused", OUTAGE + " (edited: typo)");
		assertThat(stateOf(incident)).isEqualTo("RESOLVED");
	}

	@Test
	void aBusyThreadAboutLunchIsNotAnIncident() {
		long question = post("general", "m-engineer-paused", "what's everyone having for lunch?", null, null);
		post("general", "p-moderator", "pizza", null, question);
		long third = post("general", "p-pm", "tacos", null, question);
		assertThat(decisions(third).values()).noneMatch(o -> o.startsWith("IMMEDIATE") || o.contains("CORROBORATED"));
	}
}
