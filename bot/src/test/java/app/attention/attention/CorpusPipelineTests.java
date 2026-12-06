package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole M0 corpus through the full pipeline (ingest → decide → outbox) with the fixture personas.
 * Hard rules must hold; quality numbers are printed and guarded (experiments E02, E05; acceptance gate 8).
 */
@IntegrationTest
@Import(PipelineTestConfig.class)
class CorpusPipelineTests {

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
	void corpusThroughThePipeline() throws Exception {
		TestData.clean(jdbc);
		optedInCache.clear();
		access.reset();
		dms.reset();
		dispatcher.clearRateLimits();
		FixtureSetup.install(g, guilds, enrollments, profiles);
		JsonMapper json = JsonMapper.builder().build();
		Map<Long, JsonNode> labels = new HashMap<>();
		int created = 0;
		for (String line : Files.readAllLines(Path.of("contracts/corpus/corpus.jsonl"))) {
			JsonNode r = json.readTree(line);
			long id = 1_000_000L + Long.parseLong(r.get("message_key").asString().substring(1));
			if (!"CREATE".equals(r.get("op").asString())) {
				continue;                       // edits/deletes affect deliveries in M6
			}
			long channel = g.channel(r.get("channel").asString());
			ingest.onCreate(new IncomingMessage(g.guildId, channel, null, id, g.member(r.get("author").asString()), false, null, false,
					OffsetDateTime.now(ZoneOffset.UTC), null, r.get("text").asString(),
					r.get("mentions").valueStream().map(p -> g.member(p.asString())).toList(), List.of(), false, null, 0, 0, 0,
					IncomingMessage.Origin.LIVE), true);
			labels.put(id, r.get("labels"));
			created++;
		}

		// Hard rules over every decision.
		record D(long messageId, long channelId, long userId, String outcome, String type) { }
		List<D> decisions = jdbc.sql("""
				select s.message_id, s.channel_id, d.user_id, d.outcome, d.components->>'event_type'
				from decision d join source_event s using (event_id)""")
				.query((rs, i) -> new D(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5))).list();
		for (D d : decisions) {
			assertThat(g.canView(d.userId(), d.channelId())).as("decision for someone who can't view").isTrue();
			assertThat(d.userId()).isNotIn(g.member("m-guest"), g.member("m-engineer-paused"));
		}

		// Quality numbers.
		Map<String, Map<String, Integer>> byPersona = new TreeMap<>();
		int labeled = 0, reached = 0, immediateHits = 0, immediates = 0;
		for (D d : decisions) {
			String who = g.members.entrySet().stream().filter(e -> e.getValue() == d.userId()).findFirst().orElseThrow().getKey();
			byPersona.computeIfAbsent(who, k -> new TreeMap<>()).merge(d.outcome(), 1, Integer::sum);
		}
		for (var e : labels.entrySet()) {
			Set<Long> needed = new java.util.HashSet<>();
			e.getValue().get("need_to_know").forEach(p -> needed.add(g.member(p.asString())));
			for (long user : needed) {
				labeled++;
				D d = decisions.stream().filter(x -> x.messageId() == e.getKey() && x.userId() == user).findFirst().orElse(null);
				// Reached: anything but SUPPRESS, or suppressed only because Discord itself already pinged them.
				if (d != null && (!d.outcome().equals("SUPPRESS") || nativelyPinged(e.getKey(), user))) {
					reached++;
				}
			}
		}
		for (D d : decisions) {
			if (d.outcome().equals("IMMEDIATE")) {
				immediates++;
				JsonNode l = labels.get(d.messageId());
				for (JsonNode p : l.get("need_to_know")) {
					if (g.member(p.asString()) == d.userId()) {
						immediateHits++;
					}
				}
			}
		}
		System.out.printf("Pipeline over corpus: %d messages, %d decisions%n", created, decisions.size());
		final int total = created;
		byPersona.forEach((p, m) -> System.out.printf("  %-12s %s  pushes/messages=%.1f%%%n", p, m,
				100.0 * m.getOrDefault("IMMEDIATE", 0) / total));
		long pushWorthy = jdbc.sql("""
				select count(*) from decision where reason_codes && array['SCORE_IMMEDIATE','RULE_ALWAYS']::text[]""")
				.query(Long.class).single();
		System.out.printf("  push-worthy before throttling (score or ALWAYS): %d = %.1f%% of messages x personas%n", pushWorthy,
				100.0 * pushWorthy / (created * 5.0));
		System.out.printf("  need-to-know reached (any outcome but SUPPRESS): %d/%d = %.3f%n", reached, labeled, (double) reached / labeled);
		System.out.printf("  pushes that were labeled need-to-know (push precision): %d/%d = %.3f%n", immediateHits, immediates,
				immediates == 0 ? 0 : (double) immediateHits / immediates);

		// Why labeled need-to-know messages were not reached: most common reason combinations.
		Map<String, Integer> why = new TreeMap<>();
		for (var e : labels.entrySet()) {
			for (JsonNode p : e.getValue().get("need_to_know")) {
				long user = g.member(p.asString());
				String r = jdbc.sql("""
						select d.outcome || ' ' || array_to_string(d.reason_codes, ',') || ' ' || d.components::text
						from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?""")
						.params(e.getKey(), user).query(String.class).optional().orElse("NO_DECISION (not a candidate)");
				if ((r.startsWith("SUPPRESS") && !r.contains("NATIVE_PING_DUPLICATE")) || r.startsWith("NO_DECISION")) {
					String key = e.getValue().get("template").asString() + "→" + p.asString() + " | "
							+ r.replaceAll("\\{.*", "").replaceAll(":[a-z_ ]+", "");
					why.merge(key, 1, Integer::sum);
				}
			}
		}
		why.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(12)
				.forEach(e -> System.out.printf("    missed %3d× %s%n", e.getValue(), e.getKey()));
		dispatcher.dispatchOnce();
		System.out.printf("  DMs handed to Discord in one dispatcher pass: %d (rest rate-limited/rescheduled)%n", dms.sent.size());

		assertThat((double) reached / labeled).as("need-to-know recall floor").isGreaterThanOrEqualTo(REACHED_FLOOR);
		for (var m : byPersona.values()) {
			assertThat(100.0 * m.getOrDefault("IMMEDIATE", 0) / created).as("pushes per persona ≤ 15% of messages (gate 8)")
					.isLessThanOrEqualTo(15.0);
		}
	}

	private boolean nativelyPinged(long messageId, long user) {
		return jdbc.sql("""
				select exists (select 1 from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ? and 'NATIVE_PING_DUPLICATE' = any(d.reason_codes))""")
				.params(messageId, user).query(Boolean.class).single();
	}

	/**
	 * Measured 2026-12-06 with policy v2: 488/528 = 0.924 reached, push precision 10/10, push-worthy 1.8%. Remaining misses
	 * are lexicon gaps (OTHER type) and broadcasts matching nothing the member chose (explicit-only by policy).
	 * Note: replay compresses five days into seconds, so cooldowns and hourly caps turn most pushes into digests.
	 */
	static final double REACHED_FLOOR = 0.92;
}
