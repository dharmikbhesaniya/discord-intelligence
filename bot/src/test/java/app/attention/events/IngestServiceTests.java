package app.attention.events;

import static app.attention.TestData.count;
import static app.attention.events.Messages.BACKEND_CH;
import static app.attention.events.Messages.GUILD;
import static app.attention.events.Messages.RANDOM_CH;
import static app.attention.events.Messages.bot;
import static app.attention.events.Messages.edited;
import static app.attention.events.Messages.message;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.IngestGate.Verdict;
import app.attention.guild.GuildService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class IngestServiceTests {

	static final long MEMBER = 900000000000000301L;
	static final OffsetDateTime T0 = OffsetDateTime.now(ZoneOffset.UTC);

	@Autowired IngestService ingest;
	@Autowired EventJournal journal;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired JdbcClient jdbc;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		guilds.installed(GUILD, "Acme Engineering (test)");
		guilds.setIntelligenceEnabled(GUILD, 1, 1, true);
		guilds.setIncludedChannels(GUILD, 1, 2, Set.of(BACKEND_CH));
	}

	private void optIn() {
		enrollments.optIn(GUILD, MEMBER, false, Set.of("redis"), Set.of(), Enrollment.DeliveryMode.IMMEDIATE);
	}

	private long rows(long messageId) {
		return count(jdbc, "select count(*) from source_event where message_id = ?", messageId);
	}

	private UUID eventId(long messageId, int revision) {
		return jdbc.sql("select event_id from source_event where message_id = ? and revision = ?").params(messageId, revision)
				.query(UUID.class).single();
	}

	@Test
	void storesTextEncryptedWithExpiry() {
		optIn();
		assertThat(ingest.onCreate(message(1, BACKEND_CH, "Production Redis is down"), true)).isEqualTo(Verdict.STORE);

		byte[] stored = jdbc.sql("select content_enc from source_event where message_id = 1").query(byte[].class).single();
		assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("Redis");
		assertThat(journal.content(eventId(1, 1))).contains("Production Redis is down");
		OffsetDateTime expires = jdbc.sql("select content_expires_at from source_event where message_id = 1").query(OffsetDateTime.class).single();
		assertThat(expires).isBetween(T0.plusHours(23), T0.plusHours(25));
	}

	@Test
	void excludedChannelsAreNeverStored_M3_exit() {
		optIn();
		assertThat(ingest.onCreate(message(2, RANDOM_CH, "lol meme"), true)).isEqualTo(Verdict.DROP_CHANNEL_NOT_INCLUDED);
		assertThat(rows(2)).isZero();
	}

	@Test
	void nothingIsStoredWhileTheServerIsOff() {
		optIn();
		guilds.setIntelligenceEnabled(GUILD, 1, guilds.policy(GUILD).version(), false);
		assertThat(ingest.onCreate(message(3, BACKEND_CH, "Redis is down"), true)).isEqualTo(Verdict.DROP_GUILD_INACTIVE);
		assertThat(rows(3)).isZero();
	}

	@Test
	void botMessagesAreIgnored() {
		optIn();
		ingest.onCreate(bot(message(4, BACKEND_CH, "build passed"), true, null), true);
		assertThat(rows(4)).isZero();
	}

	@Test
	void withoutOptedInMembersOnlyIdsAreKept_V_ING_06() {
		assertThat(ingest.onCreate(message(5, BACKEND_CH, "Redis is down"), true)).isEqualTo(Verdict.METADATA_ONLY);
		assertThat(rows(5)).isEqualTo(1);
		assertThat(count(jdbc, "select count(*) from source_event where message_id = 5 and content_enc is null and content_hash is null"))
				.isEqualTo(1);
	}

	@Test
	void duplicateEventsDoNotCreateSecondRow_V_ING_07() {
		optIn();
		IncomingMessage m = message(6, BACKEND_CH, "Redis is down");
		ingest.onCreate(m, true);
		ingest.onCreate(m, true);
		assertThat(rows(6)).isEqualTo(1);
	}

	@Test
	void editsBecomeNewRevisionsButStaleOrUnchangedEditsAreSkipped_V_ING_08() {
		optIn();
		IncomingMessage m = message(7, BACKEND_CH, "Standup at 10:00");
		ingest.onCreate(m, true);

		ingest.onEdit(edited(m, "Standup at 11:30", T0.plusMinutes(5)), true);
		assertThat(rows(7)).isEqualTo(2);
		assertThat(journal.content(eventId(7, 2))).contains("Standup at 11:30");

		ingest.onEdit(edited(m, "Standup at 09:00", T0.plusMinutes(1)), true);       // older than stored edit
		ingest.onEdit(edited(m, "Standup at 11:30", T0.plusMinutes(9)), true);       // same text (e.g. link preview)
		assertThat(rows(7)).isEqualTo(2);

		ingest.onEdit(edited(message(8, BACKEND_CH, "never seen"), "edited", T0), true); // unknown message
		assertThat(rows(8)).isZero();
	}

	@Test
	void deleteWipesTextOfEveryRevisionAndBlocksLaterEdits_F6() {
		optIn();
		IncomingMessage m = message(9, BACKEND_CH, "secret plan");
		ingest.onCreate(m, true);
		ingest.onEdit(edited(m, "secret plan v2", T0.plusMinutes(1)), true);

		ingest.onDelete(9);
		ingest.onDelete(9);
		ingest.onEdit(edited(m, "secret plan v3", T0.plusMinutes(2)), true);

		assertThat(rows(9)).isEqualTo(3);
		assertThat(count(jdbc, "select count(*) from source_event where message_id = 9 and content_enc is not null")).isZero();
		assertThat(jdbc.sql("select op from source_event where message_id = 9 order by revision").query(String.class).list())
				.containsExactly("CREATE", "EDIT", "DELETE");
	}

	@Test
	void zeroHourRetentionStoresNoText() {
		optIn();
		guilds.setRetention(GUILD, 1, guilds.policy(GUILD).version(), 30, 0);
		ingest.onCreate(message(10, BACKEND_CH, "Redis is down"), true);
		assertThat(count(jdbc, "select count(*) from source_event where message_id = 10 and content_enc is null")).isEqualTo(1);
	}

	@Test
	void expiredTextIsPurged_V_PRIV_02() {
		optIn();
		ingest.onCreate(message(11, BACKEND_CH, "old news"), true);
		ingest.onCreate(message(12, BACKEND_CH, "fresh news"), true);
		jdbc.sql("update source_event set content_expires_at = now() - interval '1 minute' where message_id = 11").update();

		assertThat(journal.purgeExpiredContent()).isEqualTo(1);
		assertThat(journal.content(eventId(11, 1))).isEmpty();
		assertThat(journal.content(eventId(12, 1))).contains("fresh news");
	}

	@Test
	void lastMessageIdIgnoresThreads() {
		optIn();
		ingest.onCreate(message(20, BACKEND_CH, "top level"), true);
		IncomingMessage inThread = new IncomingMessage(GUILD, BACKEND_CH, 555L, 30, MEMBER, false, null, false, T0, null, "in thread",
				java.util.List.of(), java.util.List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
		ingest.onCreate(inThread, true);
		assertThat(journal.lastMessageId(BACKEND_CH)).contains(20L);
	}
}
