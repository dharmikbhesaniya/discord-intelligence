package app.attention.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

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
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * DEV-29: search a member's inbox across their servers, and save items. Only what they can open now, only text the bot still
 * keeps, nothing from servers they can't use; a saved item is a reference to the message, never a copy.
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class SearchAndSavedTests {

	static final String OUTAGE = "Production Redis is down, checkout API returning 500 errors for everyone";
	static final String PAYMENTS = "sev1: payments API not responding, all requests timing out";

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired InboxService inbox;
	@Autowired SavedItems saved;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_100_000;
	long s1, s2, backend;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		s1 = g.guildId;
		s2 = g.guildId + 1;
		guilds.installed(s2, "Labs (test)");
		guilds.setIntelligenceEnabled(s2, 1, 1, true);
		guilds.setIncludedChannels(s2, 1, 2, Set.of(g.channel("incidents"), g.channel("backend")));
		backend = g.member("p-backend");
		enrollments.optIn(s2, backend, false, Set.of("redis"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		optedInCache.clear();
	}

	long post(long guildId, String channel, String text) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(guildId, g.channel(channel), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, text, List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		return id;
	}

	List<Long> found(InboxService.Filter f) {
		return inbox.everywhere(backend, guild -> true, f, 0).items().stream().map(i -> i.message().messageId()).toList();
	}

	static InboxService.Filter text(String q) {
		return InboxService.Filter.ANY.withSearch(q, null, false);
	}

	@Test
	void searchFindsWordsInTheMembersItemsAcrossServers_DEV29() {
		long a = post(s1, "incidents", OUTAGE);
		long b = post(s2, "incidents", "Labs: Redis is down, checkout API returning 500 errors for everyone");
		long c = post(s1, "backend", PAYMENTS);
		assertThat(found(text("REDIS"))).as("case-insensitive, both servers").contains(a, b).doesNotContain(c);
		assertThat(found(text("payments api"))).containsExactly(c);
		assertThat(found(InboxService.Filter.ANY.withSearch(null, "redis", false))).as("by topic").contains(a).doesNotContain(c);
		assertThatThrownBy(() -> found(text("x"))).as("too short").isInstanceOf(UserError.class);
	}

	/** FUT-06: what the member can't open, or was deleted, can't be found; expired text can't be searched. */
	@Test
	void hiddenDeletedAndExpiredTextCantBeFound_DEV29() {
		long deleted = post(s1, "incidents", OUTAGE);
		long kept = post(s1, "backend", PAYMENTS);
		ingest.onDelete(deleted);
		assertThat(found(text("redis"))).doesNotContain(deleted);
		jdbc.sql("update source_event set content_enc = null where message_id = ?").param(kept).update();
		assertThat(found(text("payments"))).as("text no longer kept").isEmpty();
		long another = post(s1, "backend", PAYMENTS + " again");
		access.revoke(backend);
		assertThat(found(text("payments"))).as("lost access").doesNotContain(another);
	}

	@Test
	void savedItemsAreReferencesThatOutliveTheInboxWindowButNotTheirSource_DEV29() {
		long id = post(s1, "incidents", OUTAGE);
		long other = post(s1, "backend", PAYMENTS);
		saved.save(backend, s1, id);
		assertThat(found(InboxService.Filter.ANY.withSearch(null, null, true))).containsExactly(id);
		assertThat(jdbc.sql("select count(*) from saved_item where user_id = ? and message_id = ?").params(backend, id).query(Long.class).single())
				.isEqualTo(1);
		assertThat(jdbc.sql("select column_name from information_schema.columns where table_name = 'saved_item'").query(String.class).list())
				.as("a reference only, no copied text").doesNotContain("text", "content", "content_enc");

		jdbc.sql("update decision set created_at = now() - interval '20 days' where user_id = ?").param(backend).update();
		assertThat(found(InboxService.Filter.ANY)).as("past the 7-day inbox").doesNotContain(id, other);
		assertThat(found(InboxService.Filter.ANY.withSearch(null, null, true))).as("still saved").containsExactly(id);

		ingest.onDelete(id);
		assertThat(found(InboxService.Filter.ANY.withSearch(null, null, true))).as("source deleted").isEmpty();
	}

	@Test
	void onlyYourOwnVisibleItemsCanBeSavedAndForgetRemovesThem_DEV29() {
		long id = post(s1, "incidents", OUTAGE);
		assertThatThrownBy(() -> saved.save(backend, s1, 123L)).isInstanceOf(UserError.class);
		assertThatThrownBy(() -> saved.save(g.member("m-guest"), s1, id)).as("not their item").isInstanceOf(UserError.class);
		saved.save(backend, s1, id);
		assertThat(saved.unsave(backend, s1, id)).isTrue();
		saved.save(backend, s1, id);
		enrollments.forget(s1, backend);
		assertThat(jdbc.sql("select count(*) from saved_item where user_id = ?").param(backend).query(Long.class).single()).isZero();
	}
}
