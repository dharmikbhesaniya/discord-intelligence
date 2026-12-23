package app.attention.attention;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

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
import app.attention.events.ScheduledEvents;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** DEV-27: optional message sources. Each is read only after an admin turns it on, and then works like message text. */
@IntegrationTest
@Import(PipelineTestConfig.class)
class MessageSourcesTests {

	@Autowired IngestService ingest;
	@Autowired Dispatcher dispatcher;
	@Autowired DecisionQueries decisions;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired OptedInMembers optedInCache;
	@Autowired FixtureGuild g;
	@Autowired SwitchableAccess access;
	@Autowired FakeDmSender dms;
	@Autowired JdbcClient jdbc;

	long nextId = 9_300_000;
	long backend, pm;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		jdbc.sql("update member_enrollment set quiet_start = null, quiet_end = null").update();
		optedInCache.clear();
		backend = g.member("p-backend");
		pm = g.member("p-pm");
	}

	void sources(GuildPolicy.Sources s) {
		guilds.setSources(g.guildId, 1, guilds.policy(g.guildId).version(), s);
	}

	long post(String channel, Long thread, String content, IncomingMessage.Extras extras) {
		long id = nextId++;
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel(channel), thread, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, content, List.of(), List.of(), false, null, extras.attachmentNames().size(),
				extras.embedTexts().size(), 0, IncomingMessage.Origin.LIVE, extras), true);
		return id;
	}

	boolean decided(long user, long messageId) {
		return decisions.latestFor(user, messageId).isPresent();
	}

	String storedText(long messageId) {
		return jdbc.sql("select event_id from source_event where message_id = ? order by revision desc limit 1").param(messageId)
				.query(java.util.UUID.class).optional().flatMap(id -> journalText(id)).orElse("");
	}

	@Autowired app.attention.events.JournalReader journal;

	java.util.Optional<String> journalText(java.util.UUID id) {
		return journal.find(id).map(m -> m.text() == null ? "" : m.text());
	}

	static final IncomingMessage.Extras ALERT_EMBED = new IncomingMessage.Extras(
			List.of("Production Redis is down\nCheckout API returning 500 errors for everyone"), List.of(), List.of());

	/** An alert posted only as an embed (no plain text): read once embeds are on; before, the bot saw an empty message. */
	@Test
	void embedTextIsReadOnlyWhenTurnedOn_DEV27() {
		long off = post("incidents", null, "", ALERT_EMBED);
		assertThat(storedText(off)).as("embeds off: the bot sees an empty message").doesNotContain("Redis");
		assertThat(decisions.latestFor(backend, off).map(d -> d.outcome())).as("…so no alert about it")
				.isNotEqualTo(java.util.Optional.of("IMMEDIATE"));

		sources(new GuildPolicy.Sources(true, false, false, false));
		long on = post("incidents", null, "", ALERT_EMBED);
		assertThat(storedText(on)).contains("Production Redis is down");
		assertThat(decisions.latestFor(backend, on).orElseThrow().outcome()).as("an outage alert now").isEqualTo("IMMEDIATE");
		assertThat(decisions.latestFor(backend, on).orElseThrow().reasons()).anyMatch(r -> r.contains("redis"));
	}

	@Test
	void attachmentNamesAreReadOnlyWhenTurnedOn_DEV27() {
		var file = new IncomingMessage.Extras(List.of(), List.of("redis-outage-postmortem.pdf"), List.of());
		long off = post("backend", null, "postmortem attached, please read", file);
		assertThat(storedText(off)).doesNotContain("redis-outage-postmortem.pdf");
		sources(new GuildPolicy.Sources(false, true, false, false));
		long on = post("backend", null, "postmortem attached, please read", file);
		assertThat(storedText(on)).contains("attachment: redis-outage-postmortem.pdf");
		assertThat(decisions.latestFor(backend, on).orElseThrow().reasons()).as("matched by the file name").anyMatch(r -> r.contains("redis"));
	}

	@Test
	void forumTagsAreReadOnlyWhenTurnedOn_DEV27() {
		var tags = new IncomingMessage.Extras(List.of(), List.of(), List.of("redis", "Urgent"));
		long thread = 555_000_000_000_000_777L;
		long off = post("backend", thread, "anyone else seeing timeouts on checkout?", tags);
		assertThat(storedText(off)).doesNotContain("forum tags");
		sources(new GuildPolicy.Sources(false, false, true, false));
		long on = post("backend", thread, "anyone else seeing timeouts on checkout?", tags);
		assertThat(storedText(on)).contains("forum tags: redis, Urgent");
		assertThat(decisions.latestFor(backend, on).orElseThrow().reasons()).anyMatch(r -> r.contains("redis"));
	}

	/** A scheduled event: an item for members who follow meetings, a link to the event; changes and cancellation follow. */
	@Test
	void scheduledEventsAreReadOnlyWhenTurnedOn_DEV27() {
		var start = OffsetDateTime.of(2026, 12, 24, 15, 0, 0, 0, ZoneOffset.UTC);
		var event = new ScheduledEvents.Info(g.guildId, 9_390_001L, g.channel("announcements"), g.member("m-engineer-paused"),
				"Sprint planning meeting", "Plan the next sprint", start);
		ingest.onCreate(ScheduledEvents.created(event), true, false);
		assertThat(decided(pm, event.eventId())).as("events off").isFalse();

		sources(new GuildPolicy.Sources(false, false, false, true));
		var second = new ScheduledEvents.Info(g.guildId, 9_390_002L, g.channel("announcements"), g.member("m-engineer-paused"),
				"Sprint planning meeting", "Plan the next sprint", start);
		ingest.onCreate(ScheduledEvents.created(second), true, false);
		assertThat(decided(pm, second.eventId())).as("pm follows meetings").isTrue();
		assertThat(storedText(second.eventId())).contains("Scheduled event: Sprint planning meeting", "2026-12-24 15:00 UTC");
		assertThat(journal.find(decisions.latestFor(pm, second.eventId()).orElseThrow().eventId()).orElseThrow().jumpUrl())
				.isEqualTo("https://discord.com/events/" + g.guildId + "/" + second.eventId());

		ingest.onEdit(ScheduledEvents.changed(second, start, start.plusHours(2)), true, false);
		assertThat(storedText(second.eventId())).contains("moved from 2026-12-24 15:00 UTC to 2026-12-24 17:00 UTC");
		ingest.onEdit(ScheduledEvents.cancelled(second), true, false);
		assertThat(storedText(second.eventId())).contains("cancelled");
		assertThat(count(jdbc, "select count(*) from source_event where message_id = ?", second.eventId())).as("three revisions").isEqualTo(3);
	}
}
