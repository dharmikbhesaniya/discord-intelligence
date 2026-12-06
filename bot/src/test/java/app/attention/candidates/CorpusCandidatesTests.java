package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import app.attention.FixtureGuild;
import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.enrollment.OptedInMembers;
import app.attention.guild.GuildService;
import app.attention.profile.DefaultTopics;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Candidate generation over the whole M0 corpus with the fixture personas' real settings and the fixture
 * permission matrix. Hard rules must hold for every message; recall against the human need_to_know labels is
 * measured and guarded against regressions (experiment E02 baseline).
 */
@IntegrationTest
@Import(FixtureAccessConfig.class)
class CorpusCandidatesTests {

	@Autowired CandidateEngine engine;
	@Autowired EnrollmentService enrollments;
	@Autowired ProfileService profiles;
	@Autowired GuildService guilds;
	@Autowired DefaultTopics topics;
	@Autowired FixtureGuild g;
	@Autowired JdbcClient jdbc;
	@Autowired OptedInMembers optedInCache;
	@Autowired RuleIndexCache indexCache;

	@Test
	void hardRulesHoldForEveryMessageAndRecallIsMeasured() throws Exception {
		TestData.clean(jdbc);
		optedInCache.clear();
		indexCache.clear();
		guilds.installed(g.guildId, "Acme Engineering (test)");
		guilds.setIntelligenceEnabled(g.guildId, 1, 1, true);
		for (String key : g.optedInKeys()) {
			setUpPersona(key);
		}
		long paused = g.member("m-engineer-paused");
		long guest = g.member("m-guest");
		long designer = g.member("p-designer");

		JsonMapper json = JsonMapper.builder().build();
		int labeled = 0, hits = 0, messages = 0, totalCandidates = 0;
		List<String> missed = new ArrayList<>();
		for (String line : Files.readAllLines(Path.of("contracts/corpus/corpus.jsonl"))) {
			JsonNode r = json.readTree(line);
			if (r.get("labels").isNull()) {
				continue;                                              // deletes
			}
			long channel = g.channel(r.get("channel").asString());
			if (!g.includedChannels.contains(channel)) {
				continue;                                              // never ingested (M3)
			}
			long author = g.member(r.get("author").asString());
			String text = r.get("text").asString();
			List<Long> mentions = r.get("mentions").valueStream().map(p -> g.member(p.asString())).toList();
			CandidateResult result = engine.candidates(new CandidateInput(g.guildId, channel, null, author, text, mentions, List.of(), false));
			Set<Long> got = new HashSet<>();
			result.selected().forEach(c -> got.add(c.userId()));
			messages++;
			totalCandidates += got.size();

			for (long user : got) {
				assertThat(g.canView(user, channel)).as("seq %s: candidate can view the channel", r.get("seq")).isTrue();
			}
			assertThat(got).as("seq %s", r.get("seq")).doesNotContain(author, paused, guest);
			if (text.toLowerCase().contains("kubernetes") || text.toLowerCase().contains("helm")) {
				assertThat(got).as("designer muted kubernetes").doesNotContain(designer);
			}
			if (channel == g.channel("random")) {
				assertThat(got).as("backend ignores #random").doesNotContain(g.member("p-backend"));
			}

			for (JsonNode p : r.get("labels").get("need_to_know")) {
				labeled++;
				if (got.contains(g.member(p.asString()))) {
					hits++;
				}
				else {
					missed.add(r.get("labels").get("template").asString() + "→" + p.asString());
				}
			}
		}
		double recall = (double) hits / labeled;
		System.out.printf("Candidate recall vs need_to_know: %d/%d = %.3f; avg candidates per message: %.2f over %d messages%n",
				hits, labeled, recall, (double) totalCandidates / messages, messages);
		System.out.println("Most missed (template→persona): " + top(missed));
		assertThat(recall).as("candidate recall regression guard (explicit rules only, no event types yet)").isGreaterThanOrEqualTo(RECALL_FLOOR);
	}

	/**
	 * Measured 2026-12-06: 487/569 = 0.856 with 0.93 candidates per message. Most misses need event types
	 * (meetings → designer, incidents → PM, security alerts → backend), which are only known after understanding
	 * in M5. Raise this floor when M5 adds event-type candidates.
	 */
	static final double RECALL_FLOOR = 0.85;

	private void setUpPersona(String key) {
		long id = g.member(key);
		JsonNode p = g.profile(key);
		Set<String> watched = new LinkedHashSet<>(p.get("topics").propertyNames());
		Set<String> eventTypes = new LinkedHashSet<>(p.get("event_types").valueStream().map(JsonNode::asString).toList());
		enrollments.optIn(g.guildId, id, false, watched, eventTypes, Enrollment.DeliveryMode.IMMEDIATE);
		Set<String> muted = new LinkedHashSet<>();
		List<String> always = new ArrayList<>();
		for (JsonNode rule : p.get("rules")) {
			String v = rule.get("value").asString();
			switch (rule.get("kind").asString() + "/" + rule.get("action").asString()) {
				case "TOPIC/NEVER" -> muted.add(v);
				case "KEYWORD/ALWAYS" -> always.add(v);
				default -> throw new IllegalStateException("unhandled fixture rule " + rule);
			}
		}
		profiles.setTopics(g.guildId, id, watched, muted);
		List<String> keywords = new ArrayList<>(p.get("keywords").valueStream().map(JsonNode::asString).toList());
		profiles.setKeywords(g.guildId, id, keywords, always);
		List<ChannelChoice> high = new ArrayList<>(), ignore = new ArrayList<>();
		p.get("channels").properties().forEach(e -> {
			long ch = g.channel(e.getKey());
			ChannelChoice c = new ChannelChoice(ch, e.getKey(), g.canView(id, ch));
			switch (e.getValue().asString()) {
				case "HIGH" -> high.add(c);
				case "IGNORE" -> ignore.add(c);
				default -> { }                                         // MEDIUM/LOW are not member settings in V1
			}
		});
		profiles.setChannels(g.guildId, id, high, ignore);
	}

	private static String top(List<String> items) {
		var counts = new java.util.TreeMap<Long, List<String>>(java.util.Comparator.reverseOrder());
		items.stream().collect(java.util.stream.Collectors.groupingBy(s -> s, java.util.stream.Collectors.counting()))
				.forEach((k, v) -> counts.computeIfAbsent(v, x -> new ArrayList<>()).add(k));
		return counts.entrySet().stream().limit(6).map(e -> e.getKey() + "×" + e.getValue()).toList().toString();
	}
}
