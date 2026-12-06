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
		for (D d : decisions) {
			if (d.outcome().equals("IMMEDIATE")) {
				boolean isLabeled = false;
				for (JsonNode p : labels.get(d.messageId()).get("need_to_know")) {
					isLabeled |= g.member(p.asString()) == d.userId();
				}
				if (!isLabeled) {
					System.out.printf("  FALSE PUSH: %s → %s (%s)%n", labels.get(d.messageId()).get("template").asString(),
							g.members.entrySet().stream().filter(x -> x.getValue() == d.userId()).findFirst().orElseThrow().getKey(),
							jdbc.sql("select array_to_string(reason_codes, ',') || ' ' || components::text from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?")
									.params(d.messageId(), d.userId()).query(String.class).single());
				}
			}
		}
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
		// Gate 8: compare with a plain keyword bot (notify whenever a member's topic words or keywords appear in a channel
		// they can see). "Urgent" = labeled need-to-know with HIGH urgency. Bot "push" = push-worthy before throttling.
		var topicsLex = profilesTopics();
		Map<Long, java.util.Set<String>> words = new java.util.HashMap<>();
		for (String key : g.optedInKeys()) {
			long u = g.member(key);
			java.util.Set<String> w = new java.util.HashSet<>();
			var p = profiles.profile(g.guildId, u);
			p.topics().forEach(t -> topicsLex.terms(t).forEach(term -> w.add(app.attention.text.Tokens.key(term))));
			p.keywords().forEach(k -> w.add(app.attention.text.Tokens.key(k)));
			p.alwaysKeywords().forEach(k -> w.add(app.attention.text.Tokens.key(k)));
			words.put(u, w);
		}
		int baseNotified = 0, baseCorrect = 0, botPush = 0, botPushCorrect = 0, urgent = 0, baseUrgent = 0, botUrgent = 0;
		for (var e : labels.entrySet()) {
			JsonNode l = e.getValue();
			var stored = jdbc.sql("select channel_id, author_id from source_event where message_id = ? and revision = 1").param(e.getKey())
					.query((rs, i) -> new long[] { rs.getLong(1), rs.getLong(2) }).optional();
			if (stored.isEmpty()) {
				continue;                                 // excluded channel: never stored, nobody notified by either approach
			}
			long channel = stored.get()[0];
			long author = stored.get()[1];
			String text = " " + String.join(" ", app.attention.text.Tokens.of(textOf(e.getKey()))) + " ";
			java.util.Set<Long> needed = new java.util.HashSet<>();
			l.get("need_to_know").forEach(p -> needed.add(g.member(p.asString())));
			boolean isUrgent = "HIGH".equals(l.get("urgency").asString());
			for (var w : words.entrySet()) {
				long u = w.getKey();
				if (u == author || !g.canView(u, channel)) {
					continue;
				}
				boolean base = w.getValue().stream().anyMatch(term -> text.contains(" " + term + " "));
				boolean push = jdbc.sql("""
						select exists (select 1 from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?
						and d.reason_codes && array['SCORE_IMMEDIATE','RULE_ALWAYS']::text[])""").params(e.getKey(), u).query(Boolean.class).single();
				boolean need = needed.contains(u);
				if (base) { baseNotified++; if (need) baseCorrect++; }
				if (push) { botPush++; if (need) botPushCorrect++; }
				if (need && isUrgent) {
					urgent++;
					if (base) baseUrgent++;
					if (push) botUrgent++;
					if (!push && Boolean.getBoolean("diag")) {
						String who2 = g.members.entrySet().stream().filter(x -> x.getValue() == u).findFirst().orElseThrow().getKey();
						System.out.printf("  BOT URGENT MISS: %s → %s | %s%n", l.get("template").asString(), who2,
								jdbc.sql("select coalesce((select d.outcome || ' ' || array_to_string(d.reason_codes, ',') || ' ' || d.components::text from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?), 'NO DECISION')")
										.params(e.getKey(), u).query(String.class).single());
					}
					if (base && !push) {
						String who = g.members.entrySet().stream().filter(x -> x.getValue() == u).findFirst().orElseThrow().getKey();
						System.out.printf("  URGENT MISS vs baseline: %s → %s | %s%n", l.get("template").asString(), who,
								jdbc.sql("select coalesce((select d.outcome || ' ' || array_to_string(d.reason_codes, ',') || ' ' || d.components::text from decision d join source_event s using (event_id) where s.message_id = ? and d.user_id = ?), 'NO DECISION')")
										.params(e.getKey(), u).query(String.class).single());
					}
				}
			}
		}
		double basePrecision = (double) baseCorrect / Math.max(1, baseNotified), botPrecision = (double) botPushCorrect / Math.max(1, botPush);
		double baseUrgentRecall = (double) baseUrgent / Math.max(1, urgent), botUrgentRecall = (double) botUrgent / Math.max(1, urgent);
		System.out.printf("  GATE8 keyword baseline: notified %d, precision %.3f, urgent recall %.3f (%d/%d)%n", baseNotified, basePrecision,
				baseUrgentRecall, baseUrgent, urgent);
		System.out.printf("  GATE8 bot (push-worthy): pushes %d, precision %.3f, urgent recall %.3f (%d/%d)%n", botPush, botPrecision,
				botUrgentRecall, botUrgent, urgent);
		org.assertj.core.api.Assertions.assertThat(botPrecision).as("gate 8: push precision beats the keyword baseline").isGreaterThan(basePrecision);
		org.assertj.core.api.Assertions.assertThat(botUrgentRecall).as("gate 8: urgent recall at least the keyword baseline")
				.isGreaterThanOrEqualTo(baseUrgentRecall);

		dispatcher.dispatchOnce();
		System.out.printf("  DMs handed to Discord in one dispatcher pass: %d (rest rate-limited/rescheduled)%n", dms.sent.size());

		assertThat((double) reached / labeled).as("need-to-know recall floor").isGreaterThanOrEqualTo(REACHED_FLOOR);
		for (var m : byPersona.values()) {
			assertThat(100.0 * m.getOrDefault("IMMEDIATE", 0) / created).as("pushes per persona ≤ 15% of messages (gate 8)")
					.isLessThanOrEqualTo(15.0);
		}
	}

	@Autowired app.attention.profile.DefaultTopics defaultTopics;

	private app.attention.profile.DefaultTopics profilesTopics() {
		return defaultTopics;
	}

	private String textOf(long messageId) {
		return jdbc.sql("select event_id from source_event where message_id = ? and revision = 1").param(messageId)
				.query(java.util.UUID.class).optional().flatMap(id -> journal.find(id)).map(m -> m.text() == null ? "" : m.text()).orElse("");
	}

	@Autowired app.attention.events.JournalReader journal;

	private boolean nativelyPinged(long messageId, long user) {
		return jdbc.sql("""
				select exists (select 1 from decision d join source_event s using (event_id)
				where s.message_id = ? and d.user_id = ? and 'NATIVE_PING_DUPLICATE' = any(d.reason_codes))""")
				.params(messageId, user).query(Boolean.class).single();
	}

	/**
	 * Measured 2026-12-06 (M8, after dev-set tuning): 499/528 = 0.945 reached, push precision 16/17, gate 8 precision 0.902 vs 0.515 and urgent recall 0.936 vs 0.795 against a keyword bot. Remaining misses
	 * are lexicon gaps (OTHER type) and broadcasts matching nothing the member chose (explicit-only by policy).
	 * Note: replay compresses five days into seconds, so cooldowns and hourly caps turn most pushes into digests.
	 */
	static final double REACHED_FLOOR = 0.94;
}
