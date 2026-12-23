package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.FixtureGuild;
import app.attention.profile.Profile;
import org.junit.jupiter.api.Test;

/** Engine rules on hand-built profiles; access comes from the fixture guild's permission matrix. */
class CandidateEngineTests {

	final FixtureGuild g = new FixtureGuild();
	final long backend = g.member("p-backend"), devops = g.member("p-devops"), designer = g.member("p-designer"),
			moderator = g.member("p-moderator"), pm = g.member("p-pm"), guest = g.member("m-guest");
	final Map<String, List<String>> terms = Map.of("redis", List.of("redis", "cache"), "kubernetes", List.of("kubernetes", "k8s"),
			"design", List.of("design", "figma"), "release", List.of("release"));

	static Profile profile(Set<String> topics, Set<String> muted, List<String> keywords, List<String> always, Map<Long, Profile.ChannelLevel> ch) {
		return new Profile(topics, muted, keywords, always, ch, Set.of());
	}

	CandidateEngine engine(Map<Long, Profile> profiles) {
		RuleIndex index = RuleIndex.compile(profiles.keySet(), profiles, t -> terms.getOrDefault(t, List.of()));
		RuleIndexCache cache = new RuleIndexCache(null, null, null) {
			@Override
			RuleIndex get(long guildId) {
				return index;
			}
		};
		return new CandidateEngine(cache, g);
	}

	CandidateInput msg(String channel, long author, String text) {
		return new CandidateInput(g.guildId, g.channel(channel), null, author, text, List.of(), List.of(), false);
	}

	Map<Long, Profile> team() {
		Map<Long, Profile> p = new HashMap<>();
		p.put(backend, profile(Set.of("redis"), Set.of(), List.of(), List.of(), Map.of()));
		p.put(devops, profile(Set.of("kubernetes", "redis"), Set.of(), List.of(), List.of("sev1"), Map.of()));
		p.put(designer, profile(Set.of("design"), Set.of("kubernetes"), List.of(), List.of(), Map.of(g.channel("design"), Profile.ChannelLevel.HIGH)));
		p.put(pm, profile(Set.of("release"), Set.of(), List.of(), List.of(), Map.of(g.channel("random"), Profile.ChannelLevel.IGNORE)));
		return p;
	}

	@Test
	void twoMembersGetDifferentCandidateSetsForDifferentMessages_M4_exit() {
		CandidateEngine e = engine(team());
		assertThat(e.candidates(msg("incidents", pm, "Redis is down")).selected()).extracting(Candidate::userId)
				.containsExactlyInAnyOrder(backend, devops);
		assertThat(e.candidates(msg("design", pm, "new figma file")).selected()).extracting(Candidate::userId)
				.containsExactly(designer);
	}

	@Test
	void membersWhoCannotSeeTheChannelAreNeverCandidates_M4_exit() {
		// #devops is visible to engineers only; the designer watches redis too here.
		Map<Long, Profile> p = team();
		p.put(designer, profile(Set.of("redis"), Set.of(), List.of(), List.of(), Map.of()));
		CandidateResult r = engine(p).candidates(msg("devops", backend, "redis cache misses"));
		assertThat(r.selected()).extracting(Candidate::userId).containsExactly(devops);
		assertThat(r.denied()).isEqualTo(1);
	}

	@Test
	void unknownMembersFailClosed_V_AUTH_04() {
		Map<Long, Profile> p = Map.of(999L, profile(Set.of("redis"), Set.of(), List.of(), List.of(), Map.of()));
		CandidateResult r = engine(p).candidates(msg("general", backend, "redis"));
		assertThat(r.selected()).isEmpty();
		assertThat(r.denied()).isEqualTo(1);
	}

	@Test
	void authorIsNeverNotifiedAboutTheirOwnMessage_V_AUTH_05() {
		assertThat(engine(team()).candidates(msg("incidents", backend, "Redis is down")).selected()).extracting(Candidate::userId)
				.containsExactly(devops);
	}

	@Test
	void mutedTopicBeatsEverythingEvenAMention_V_DEC_03() {
		CandidateInput in = new CandidateInput(g.guildId, g.channel("design"), null, pm, "kubernetes design question",
				List.of(designer), List.of(), false);
		CandidateResult r = engine(team()).candidates(in);
		assertThat(r.selected()).extracting(Candidate::userId).doesNotContain(designer);
		assertThat(r.excluded()).isEqualTo(1);
	}

	@Test
	void ignoredChannelExcludesTheMember() {
		assertThat(engine(team()).candidates(msg("random", backend, "release party")).selected()).isEmpty();
	}

	@Test
	void importantChannelAloneMakesACandidate() {
		Candidate c = engine(team()).candidates(msg("design", pm, "hello")).selected().get(0);
		assertThat(c.userId()).isEqualTo(designer);
		assertThat(c.has(Reason.CHANNEL_HIGH)).isTrue();
	}

	/** DEV-13 (R-RULE-02, 03): a muted topic and an ignored channel each beat an always keyword; no bypass until both go. */
	@Test
	void muteAndIgnoreBeatAnAlwaysKeywordUntilBothAreRemoved_DEV13() {
		CandidateInput in = msg("incidents", pm, "SEV1 redis outage");
		Map<Long, Profile> p = team();
		p.put(devops, profile(Set.of("kubernetes"), Set.of("redis"), List.of(), List.of("sev1"), Map.of(g.channel("incidents"), Profile.ChannelLevel.IGNORE)));
		assertThat(engine(p).candidates(in).selected()).extracting(Candidate::userId).doesNotContain(devops);
		p.put(devops, profile(Set.of("kubernetes"), Set.of(), List.of(), List.of("sev1"), Map.of(g.channel("incidents"), Profile.ChannelLevel.IGNORE)));
		assertThat(engine(p).candidates(in).selected()).as("unmuted, still ignored").extracting(Candidate::userId).doesNotContain(devops);
		p.put(devops, profile(Set.of("kubernetes"), Set.of("redis"), List.of(), List.of("sev1"), Map.of()));
		assertThat(engine(p).candidates(in).selected()).as("not ignored, still muted").extracting(Candidate::userId).doesNotContain(devops);
		p.put(devops, profile(Set.of("kubernetes"), Set.of(), List.of(), List.of("sev1"), Map.of()));
		assertThat(engine(p).candidates(in).selected()).as("both removed").extracting(Candidate::userId).contains(devops);
	}

	@Test
	void alwaysKeywordIsTheStrongestReason() {
		Candidate c = engine(team()).candidates(msg("incidents", pm, "SEV1 redis outage")).selected().get(0);
		assertThat(c.userId()).isEqualTo(devops);
		assertThat(c.matches()).extracting(Object::toString).contains("ALWAYS_KEYWORD:sev1", "TOPIC:redis");
	}

	@Test
	void mentionsRoleMentionsAndEveryone() {
		Map<Long, Profile> p = team();
		p.put(moderator, profile(Set.of(), Set.of(), List.of(), List.of(), Map.of()));
		CandidateEngine e = engine(p);
		CandidateInput mention = new CandidateInput(g.guildId, g.channel("general"), null, pm, "hi", List.of(moderator, guest), List.of(), false);
		assertThat(e.candidates(mention).selected()).extracting(Candidate::userId).as("guest is not opted in").containsExactly(moderator);

		CandidateInput roleMention = new CandidateInput(g.guildId, g.channel("general"), null, pm, "hi", List.of(),
				List.of(g.roles.get("oncall")), false);
		assertThat(e.candidates(roleMention).selected()).extracting(Candidate::userId).containsExactlyInAnyOrder(backend, devops);

		CandidateInput everyone = new CandidateInput(g.guildId, g.channel("leads-private"), null, pm, "hi", List.of(), List.of(), true);
		assertThat(e.candidates(everyone).selected()).extracting(Candidate::userId).as("only members who can see the private channel")
				.containsExactly(moderator);
	}

	/** DEV-19 (R-DEL-01): everyone up to the ceiling is kept, strongest first; batches of 200 are numbered; only past 1000 overflow. */
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(ints = { 199, 200, 201, 250, 1000, 1001 })
	void everyoneUpToTheCeilingIsKeptInBatchesOf200_DEV19(int members) {
		CandidateResult r = engineFor(members).candidates(new CandidateInput(1, 2, null, 0, "sev1 redis", List.of(), List.of(), false));
		assertThat(r.selected()).hasSize(Math.min(members, CandidateEngine.MAX_RECIPIENTS));
		assertThat(r.overflow()).hasSize(Math.max(0, members - CandidateEngine.MAX_RECIPIENTS));
		assertThat(r.selected().subList(0, 5)).as("strongest first").allMatch(c -> c.has(Reason.ALWAYS_KEYWORD));
		assertThat(CandidateEngine.batch(0)).isZero();
		assertThat(CandidateEngine.batch(199)).isZero();
		assertThat(CandidateEngine.batch(200)).isEqualTo(1);
		assertThat(CandidateEngine.batch(999)).isEqualTo(4);
	}

	private CandidateEngine engineFor(int members) {
		Map<Long, Profile> p = new HashMap<>();
		app.attention.authorization.MemberAccess everyoneSees = new app.attention.authorization.MemberAccess() {
			@Override
			public app.attention.authorization.Access canView(long guildId, long userId, long channelId, Long threadId) {
				return app.attention.authorization.Access.ALLOWED;
			}

			@Override
			public Set<Long> roleIds(long guildId, long userId) {
				return Set.of();
			}
		};
		for (long u = 1; u <= members; u++) {
			p.put(u, profile(Set.of("redis"), Set.of(), List.of(), u <= 5 ? List.of("sev1") : List.of(), Map.of()));
		}
		RuleIndex index = RuleIndex.compile(p.keySet(), p, t -> terms.getOrDefault(t, List.of()));
		CandidateEngine e = new CandidateEngine(new RuleIndexCache(null, null, null) {
			@Override
			RuleIndex get(long guildId) {
				return index;
			}
		}, everyoneSees);
		return e;
	}
}
