package app.attention.attention;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.attention.FakeDmSender;
import app.attention.FixtureGuild;
import app.attention.FixtureSetup;
import app.attention.IntegrationTest;
import app.attention.PipelineTestConfig;
import app.attention.SwitchableAccess;
import app.attention.TestData;
import app.attention.TestcontainersConfiguration;
import app.attention.delivery.Dispatcher;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Load/burst/soak benchmark (M8, acceptance gate "load 100 ev/s"). Corpus messages are posted from one thread
 * (like JDA's single gateway thread per shard) at a fixed rate through the real async lanes and dispatcher. The
 * fake Discord takes {@code load.sendDelayMs} per DM. Results go to target/benchmarks/*.json.
 *
 *   ./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none -Dload.rate=100 -Dload.seconds=60 -Dload.burstRate=300 -Dload.burstSeconds=10
 */
@Tag("load")
@SpringBootTest(properties = { "attention.discord.enabled=false", "attention.pipeline.async=true",
		"attention.delivery.dispatcher-enabled=true", "attention.digest.enabled=false",
		"attention.security.content-key=" + IntegrationTest.TEST_CONTENT_KEY })
@Import({ TestcontainersConfiguration.class, PipelineTestConfig.class })
class LoadTests {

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

	@Test
	void sustainedLoadThenBurst() throws Exception {
		int rate = Integer.getInteger("load.rate", 100);
		int seconds = Integer.getInteger("load.seconds", 60);
		int burstRate = Integer.getInteger("load.burstRate", 300);
		int burstSeconds = Integer.getInteger("load.burstSeconds", 10);
		dms.sendDelayMs = Long.getLong("load.sendDelayMs", 150);

		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		List<JsonNode> corpus = new ArrayList<>();
		JsonMapper json = JsonMapper.builder().build();
		for (String line : Files.readAllLines(Path.of("contracts/corpus/corpus.jsonl"))) {
			JsonNode r = json.readTree(line);
			if ("CREATE".equals(r.get("op").asString()) && g.includedChannels.contains(g.channel(r.get("channel").asString()))) {
				corpus.add(r);
			}
		}
		var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
		long cpu0 = os.getProcessCpuTime();
		Instant t0 = Instant.now();

		Map<String, Object> phases = new LinkedHashMap<>();
		long[] nextId = { 50_000_000L };
		phases.put("sustained", drive(corpus, rate, seconds, nextId));
		phases.put("burst", drive(corpus, burstRate, burstSeconds, nextId));

		// Drain: wait until every message is decided (bounded).
		Instant stop = Instant.now();
		long unprocessed;
		do {
			Thread.sleep(200);
			unprocessed = jdbc.sql("select count(*) from source_event where processed_at is null").query(Long.class).single();
		} while (unprocessed > 0 && Duration.between(stop, Instant.now()).toSeconds() < 120);
		Duration drain = Duration.between(stop, Instant.now());
		Thread.sleep(3000);                                                    // let the dispatcher catch up on ready DMs

		result0FirstDm = percentiles("""
				select extract(epoch from first_sent - received) * 1000 from (
				  select o.user_id, min(o.sent_at) as first_sent, min(s.received_at) as received
				  from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
				  where o.status = 'SENT' group by o.user_id) x""");
		Map<String, Object> fanout = fanout(Integer.getInteger("load.fanout", 200), nextId);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("when", t0.toString());
		result.put("machine", System.getProperty("os.name") + " " + System.getProperty("os.arch") + ", " + Runtime.getRuntime().availableProcessors() + " CPUs");
		result.put("java", System.getProperty("java.version"));
		result.put("config", Map.of("rate", rate, "seconds", seconds, "burstRate", burstRate, "burstSeconds", burstSeconds,
				"sendDelayMs", dms.sendDelayMs, "lanes", "urgent 4 / normal 8 virtual threads", "db", "PostgreSQL 17 in Docker (Testcontainers)"));
		result.put("phases", phases);
		result.put("timelinePerMinute", timeline);
		result.put("drainAfterLoadMs", drain.toMillis());
		result.put("unprocessedAtEnd", unprocessed);
		result.put("decisionLatencyMs", percentiles("""
				select extract(epoch from d.created_at - s.received_at) * 1000 from decision d join source_event s using (event_id)"""));
		result.put("firstDmPerMemberLatencyMs", result0FirstDm);
		result.put("fanout", fanout);
		result.put("dmLatencyMs", percentiles("""
				select extract(epoch from o.sent_at - s.received_at) * 1000
				from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id) where o.status = 'SENT'"""));
		result.put("outcomes", jdbc.sql("select outcome, count(*) from decision group by 1 order by 1")
				.query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2))).list().stream()
				.collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, java.util.TreeMap::new)));
		result.put("dmsSent", dms.sent.size());                                   // DMs, each carrying one or more items (P59)
		result.put("outbox", jdbc.sql("select status || coalesce('/' || last_error, ''), count(*) from delivery_outbox group by 1 order by 1")
				.query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2))).list().stream()
				.collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, java.util.TreeMap::new)));
		System.gc();
		Runtime rt = Runtime.getRuntime();
		result.put("heapUsedAfterGcMiB", (rt.totalMemory() - rt.freeMemory()) / (1 << 20));
		result.put("processRssMiB", rssMiB());
		result.put("cpuSeconds", (os.getProcessCpuTime() - cpu0) / 1e9);
		result.put("note", "Process figures include the JUnit/Spring test runtime and Testcontainers client, not only the bot.");

		String out = json.writerWithDefaultPrettyPrinter().writeValueAsString(result);
		Path dir = Path.of("target/benchmarks");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("load-" + t0.toString().replace(':', '-') + ".json"), out);
		System.out.println("LOAD RESULT\n" + out);
		org.assertj.core.api.Assertions.assertThat(unprocessed).as("nothing lost").isZero();
	}

	private Map<String, Object> result0FirstDm;
	private final List<Map<String, Object>> timeline = new ArrayList<>();

	/** One critical outage relevant to {@code members} opted-in members: how fast does everyone get the DM? */
	private Map<String, Object> fanout(int members, long[] nextId) throws InterruptedException {
		access.allowUnknownMembers = true;
		long base = 990_000_000_000_000_000L;
		for (int i = 0; i < members; i++) {
			enrollments.optIn(g.guildId, base + i, false, java.util.Set.of("redis"), java.util.Set.of("INCIDENT"),
					app.attention.enrollment.Enrollment.DeliveryMode.IMMEDIATE);
		}
		dispatcher.clearRateLimits();
		long id = nextId[0]++;
		Instant start = Instant.now();
		ingest.onCreate(new IncomingMessage(g.guildId, g.channel("incidents"), null, id, g.member("m-engineer-paused"), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), null, "Production Redis is down, checkout API returning 500 errors for everyone",
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
		long sent, immediate;
		do {
			Thread.sleep(100);
			sent = jdbc.sql("""
					select count(*) from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
					where s.message_id = ? and o.status = 'SENT' and o.user_id >= ?""").params(id, base).query(Long.class).single();
			immediate = jdbc.sql("""
					select count(*) from decision d join source_event s using (event_id)
					where s.message_id = ? and d.outcome = 'IMMEDIATE' and d.user_id >= ?""").params(id, base).query(Long.class).single();
		} while ((immediate == 0 || sent < immediate) && Duration.between(start, Instant.now()).toSeconds() < 60);
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("members", members);
		m.put("immediate", immediate);
		m.put("sent", sent);
		m.put("allSentAfterMs", Duration.between(start, Instant.now()).toMillis());
		m.put("outcomes", jdbc.sql("""
				select d.outcome || coalesce('/' || o.status || coalesce(':' || o.last_error, ''), '') || ' ' || array_to_string(d.reason_codes, ','), count(*)
				from decision d join source_event s using (event_id) left join delivery_outbox o using (decision_id)
				where s.message_id = ? and d.user_id >= ? group by 1 order by 2 desc""").params(id, base)
				.query((rs, i) -> rs.getString(1) + " ×" + rs.getLong(2)).list());
		m.put("latencyMs", percentiles("""
				select extract(epoch from o.sent_at - s.received_at) * 1000
				from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
				where o.status = 'SENT' and s.message_id = """ + id));
		return m;
	}

	private Map<String, Object> drive(List<JsonNode> corpus, int rate, int seconds, long[] nextId) throws InterruptedException {
		long total = (long) rate * seconds;
		long periodNanos = 1_000_000_000L / rate;
		long start = System.nanoTime();
		long maxIngestMicros = 0;
		long sumIngestMicros = 0;
		int maxQueued = 0;
		for (long i = 0; i < total; i++) {
			long due = start + i * periodNanos;
			long wait = due - System.nanoTime();
			if (wait > 0) {
				Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
			}
			JsonNode r = corpus.get((int) (i % corpus.size()));
			long t = System.nanoTime();
			ingest.onCreate(new IncomingMessage(g.guildId, g.channel(r.get("channel").asString()), null, nextId[0]++,
					g.member(r.get("author").asString()), false, null, false, OffsetDateTime.now(ZoneOffset.UTC), null,
					r.get("text").asString(), r.get("mentions").valueStream().map(p -> g.member(p.asString())).toList(), List.of(), false,
					null, 0, 0, 0, IncomingMessage.Origin.LIVE), true);
			long micros = (System.nanoTime() - t) / 1000;
			maxIngestMicros = Math.max(maxIngestMicros, micros);
			sumIngestMicros += micros;
			if (i % 50 == 0) {
				maxQueued = Math.max(maxQueued, jdbc.sql("select count(*) from source_event where processed_at is null").query(Integer.class).single());
			}
			if (i % ((long) rate * 60) == 0) {                               // once a minute: memory and backlog over time (soak)
				Runtime rt = Runtime.getRuntime();
				timeline.add(Map.of("minute", i / ((long) rate * 60), "heapUsedMiB", (rt.totalMemory() - rt.freeMemory()) / (1 << 20),
						"rssMiB", rssMiB(), "unprocessed", jdbc.sql("select count(*) from source_event where processed_at is null").query(Long.class).single()));
			}
		}
		double elapsed = (System.nanoTime() - start) / 1e9;
		return Map.of("messages", total, "targetRate", rate, "achievedRate", Math.round(total / elapsed * 10) / 10.0,
				"ingestAvgMicros", sumIngestMicros / total, "ingestMaxMicros", maxIngestMicros, "maxUnprocessedBacklog", maxQueued);
	}

	private Map<String, Object> percentiles(String valuesSql) {
		return jdbc.sql("select count(*), percentile_cont(0.5) within group (order by v), percentile_cont(0.95) within group (order by v), "
				+ "percentile_cont(0.99) within group (order by v), max(v) from (" + valuesSql + ") as t(v)")
				.query((rs, i) -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("n", rs.getLong(1));
					m.put("p50", Math.round(rs.getDouble(2)));
					m.put("p95", Math.round(rs.getDouble(3)));
					m.put("p99", Math.round(rs.getDouble(4)));
					m.put("max", Math.round(rs.getDouble(5)));
					return m;
				}).single();
	}

	private static long rssMiB() {
		try {
			Process p = new ProcessBuilder("ps", "-o", "rss=", "-p", String.valueOf(ProcessHandle.current().pid())).start();
			return Long.parseLong(new String(p.getInputStream().readAllBytes()).strip()) / 1024;
		}
		catch (Exception e) {
			return -1;
		}
	}
}
