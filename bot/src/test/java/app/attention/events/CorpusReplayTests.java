package app.attention.events;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Replays the whole M0 synthetic corpus (contracts/corpus/corpus.jsonl, 1,000 rows) through ingestion with the
 * fixture guild's settings and checks the journal against what the corpus says should happen.
 */
@IntegrationTest
class CorpusReplayTests {

	static final Path CONTRACTS = Path.of("contracts");
	static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired IngestService ingest;
	@Autowired EventJournal journal;
	@Autowired GuildService guilds;
	@Autowired EnrollmentService enrollments;
	@Autowired JdbcClient jdbc;

	@Test
	void replayMatchesTheCorpus() throws IOException {
		TestData.clean(jdbc);
		JsonNode fixture = JSON.readTree(CONTRACTS.resolve("fixtures/guild.json").toFile());
		long guildId = Long.parseLong(fixture.get("guild").get("id").asString());
		Map<String, Long> channelIds = new HashMap<>();
		Set<Long> included = new HashSet<>();
		fixture.get("channels").properties().forEach(e -> {
			long id = Long.parseLong(e.getValue().get("id").asString());
			channelIds.put(e.getKey(), id);
			if (e.getValue().get("included").asBoolean()) {
				included.add(id);
			}
		});
		Map<String, Long> memberIds = new HashMap<>();
		fixture.get("members").properties().forEach(e -> memberIds.put(e.getKey(), Long.parseLong(e.getValue().get("id").asString())));

		guilds.installed(guildId, "Acme Engineering (test)");
		guilds.setIntelligenceEnabled(guildId, 1, 1, true);
		guilds.setIncludedChannels(guildId, 1, 2, included);
		fixture.get("members").properties().forEach(e -> {
			JsonNode profile = e.getValue().get("profile");
			if ("OPTED_IN".equals(e.getValue().get("enrollment").asString())) {
				Set<String> topics = new LinkedHashSet<>(profile.get("topics").propertyNames());
				enrollments.optIn(guildId, memberIds.get(e.getKey()), false, topics, Set.of(), Enrollment.DeliveryMode.IMMEDIATE);
			}
		});

		List<JsonNode> rows = Files.readAllLines(CONTRACTS.resolve("corpus/corpus.jsonl")).stream().map(JSON::readTree).toList();
		Map<String, String> originalText = new HashMap<>();
		Set<String> deleted = new HashSet<>();
		int expectedCreates = 0, expectedEdits = 0, expectedDeletes = 0;
		for (JsonNode r : rows) {
			String key = r.get("message_key").asString();
			long channelId = channelIds.get(r.get("channel").asString());
			boolean in = included.contains(channelId);
			IncomingMessage m = new IncomingMessage(guildId, channelId, null, messageId(key),
					memberIds.get(r.get("author").asString()), false, null, false,
					OffsetDateTime.parse(r.get("ts").asString()), null, r.get("text").isNull() ? null : r.get("text").asString(),
					r.get("mentions").valueStream().map(p -> memberIds.get(p.asString())).toList(), List.of(), false, null, 0, 0, 0,
					IncomingMessage.Origin.LIVE);
			switch (r.get("op").asString()) {
				case "CREATE" -> {
					ingest.onCreate(m, true);
					originalText.put(key, m.content());
					expectedCreates += in ? 1 : 0;
				}
				case "EDIT" -> {
					ingest.onEdit(Messages.edited(m, m.content(), m.createdAt()), true);
					expectedEdits += in ? 1 : 0;
				}
				case "DELETE" -> {
					ingest.onDelete(messageId(key));
					deleted.add(key);
					expectedDeletes += in ? 1 : 0;
				}
				default -> throw new IllegalStateException(r.toString());
			}
		}

		assertThat(count(jdbc, "select count(*) from source_event where op = 'CREATE'")).isEqualTo(expectedCreates);
		assertThat(count(jdbc, "select count(*) from source_event where op = 'EDIT'")).isEqualTo(expectedEdits);
		assertThat(count(jdbc, "select count(*) from source_event where op = 'DELETE'")).isEqualTo(expectedDeletes);
		assertThat(count(jdbc, "select count(*) from source_event where channel_id = ?", channelIds.get("hr-private")))
				.as("excluded channel").isZero();
		assertThat(count(jdbc, """
				select count(*) from source_event s where content_enc is not null
				and exists (select 1 from source_event d where d.message_id = s.message_id and d.op = 'DELETE')"""))
				.as("deleted messages keep no text").isZero();

		int checked = 0;
		for (var e : originalText.entrySet()) {
			if (deleted.contains(e.getKey())) {
				continue;
			}
			UUID id = jdbc.sql("select event_id from source_event where message_id = ? and revision = 1")
					.param(messageId(e.getKey())).query(UUID.class).optional().orElse(null);
			if (id != null) {
				assertThat(journal.content(id)).contains(ContentNormalizer.normalize(e.getValue()));
				checked++;
			}
		}
		assertThat(checked).isEqualTo(expectedCreates - (int) deleted.stream()
				.filter(k -> count(jdbc, "select count(*) from source_event where message_id = ? and op = 'CREATE'", messageId(k)) > 0).count());
		assertThat(expectedCreates).isGreaterThan(900);
	}

	static long messageId(String key) {
		return 1_000_000L + Long.parseLong(key.substring(1));
	}
}
