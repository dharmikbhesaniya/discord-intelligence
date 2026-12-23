package app.attention.candidates;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.authorization.MemberAccess;
import app.attention.text.Tokens;
import org.springframework.stereotype.Service;

/**
 * Who might need to know about a message (blueprint §6.5, §6.6). Never scans all members: only members whose
 * own explicit rules hit, who were mentioned, or who marked the channel important. Then removes members by
 * their NEVER/IGNORE settings, the author, and anyone who cannot see the message (auth #1). DEV-19: up to 1000 members
 * are kept, strongest first, in batches of 200.
 */
@Service
public class CandidateEngine {

	/** DEV-19: members are handled in batches of this size, strongest first; each later batch's DMs wait a minute more. */
	public static final int CAP = 200;
	/** DEV-19: the most members one message can reach by DM (5 batches); beyond it, inbox only (V-AUTH-06). */
	public static final int MAX_RECIPIENTS = 1000;

	/** The batch (0 = first) of the member at this position in {@link CandidateResult#selected()}. */
	public static int batch(int index) {
		return index / CAP;
	}

	private final RuleIndexCache indexes;
	private final MemberAccess access;

	/** Members of a server who turned age-restricted channels on (only asked when a message is from such a channel). */
	private final java.util.function.LongFunction<Set<Long>> ageRestrictedOptIns;

	@org.springframework.beans.factory.annotation.Autowired
	CandidateEngine(RuleIndexCache indexes, MemberAccess access, app.attention.enrollment.EnrollmentService enrollments) {
		this.indexes = indexes;
		this.access = access;
		this.ageRestrictedOptIns = enrollments::ageRestrictedOptIns;
	}

	CandidateEngine(RuleIndexCache indexes, MemberAccess access) {
		this.indexes = indexes;
		this.access = access;
		this.ageRestrictedOptIns = g -> Set.of();
	}

	public CandidateResult candidates(CandidateInput in) {
		RuleIndex index = indexes.get(in.guildId());
		Map<Long, List<Candidate.Match>> found = new LinkedHashMap<>();
		Set<Long> muted = new HashSet<>();

		Map<Integer, Set<String>> rulePhrases = new java.util.HashMap<>();
		Set<Integer> ruleTopics = new HashSet<>();
		for (RuleIndex.Target t : index.phrases.scan(Tokens.of(in.text()))) {
			switch (t.kind()) {
				case MUTED -> muted.add(t.userId());
				case TOPIC -> add(found, t.userId(), Reason.TOPIC, t.label());
				case KEYWORD -> add(found, t.userId(), Reason.KEYWORD, t.label());
				case ALWAYS -> add(found, t.userId(), Reason.ALWAYS_KEYWORD, t.label());
				case RULE_PHRASE -> rulePhrases.computeIfAbsent(t.rule(), r -> new HashSet<>()).add(t.label());
				case RULE_TOPIC -> ruleTopics.add(t.rule());
				case CUSTOM_KIND -> add(found, t.userId(), Reason.CUSTOM_KIND, t.label());
			}
		}
		// P68: interests the AI matched by meaning. Only for members not already matched to that same interest by its words.
		for (String key : in.meaning()) {
			RuleIndex.Interest interest = index.interests.get(key);
			if (interest == null) {
				continue;
			}
			for (long user : interest.users()) {
				boolean byWords = found.getOrDefault(user, List.of()).stream().anyMatch(m -> interest.label().equals(m.detail()));
				if (!byWords) {
					add(found, user, Reason.MEANING, interest.label());
				}
			}
		}
		Set<Integer> rulesToCheck = new java.util.TreeSet<>(index.structuralRules);
		rulesToCheck.addAll(rulePhrases.keySet());
		rulesToCheck.addAll(ruleTopics);
		for (int i : rulesToCheck) {
			RuleIndex.CompiledRule cr = index.rules.get(i);
			if (!matches(cr.rule(), rulePhrases.getOrDefault(i, Set.of()), ruleTopics.contains(i), in)) {
				continue;
			}
			switch (cr.rule().action()) {
				case NEVER -> muted.add(cr.userId());                               // a member's own "never" beats everything
				case NOTIFY -> add(found, cr.userId(), Reason.CUSTOM_NOTIFY, cr.rule().name());
				case IMPORTANT -> add(found, cr.userId(), Reason.CUSTOM_RULE, cr.rule().name());
				case DIGEST -> add(found, cr.userId(), Reason.CUSTOM_DIGEST, cr.rule().name());
			}
		}
		for (long user : in.mentionedUsers()) {
			if (index.members.contains(user)) {
				add(found, user, Reason.MENTIONED, null);
			}
		}
		if (!in.mentionedRoles().isEmpty()) {
			for (long user : index.members) {
				Set<Long> roles = access.roleIds(in.guildId(), user);
				in.mentionedRoles().stream().filter(roles::contains).findFirst()
						.ifPresent(role -> add(found, user, Reason.ROLE_MENTIONED, String.valueOf(role)));
			}
		}
		if (in.mentionsEveryone()) {
			index.members.forEach(user -> add(found, user, Reason.EVERYONE_MENTIONED, null));
		}
		index.highChannels.getOrDefault(in.channelId(), Set.of()).forEach(user -> add(found, user, Reason.CHANNEL_HIGH, null));
		if (in.eventType() != null) {
			index.eventTypes.getOrDefault(in.eventType(), Set.of()).forEach(user -> add(found, user, Reason.EVENT_TYPE, in.eventType()));
		}

		Set<Long> ignored = index.ignoredChannels.getOrDefault(in.channelId(), Set.of());
		// Age-restricted (NSFW) channel: only members who turned such channels on for themselves (the server allowed it at ingest).
		Set<Long> ageOk = access.ageRestricted(in.guildId(), in.channelId()).orElse(false) ? ageRestrictedOptIns.apply(in.guildId()) : null;
		int excluded = 0;
		int denied = 0;
		List<Candidate> eligible = new ArrayList<>();
		List<Candidate> noAccess = new ArrayList<>();
		for (var e : found.entrySet()) {
			long user = e.getKey();
			if (user == in.authorId()) {
				continue;                                                    // V-AUTH-05
			}
			if (muted.contains(user) || ignored.contains(user) || (ageOk != null && !ageOk.contains(user))) {
				excluded++;                                                  // V-DEC-03: NEVER beats everything
				continue;
			}
			if (!access.canView(in.guildId(), user, in.channelId(), in.threadId()).allowed()) {
				denied++;                                                    // V-AUTH-02..04
				noAccess.add(new Candidate(user, List.copyOf(e.getValue())));
				continue;
			}
			eligible.add(new Candidate(user, List.copyOf(e.getValue())));
		}
		eligible.sort(Comparator.comparingDouble(Candidate::strength).reversed().thenComparingLong(Candidate::userId));
		List<Candidate> selected = eligible.subList(0, Math.min(MAX_RECIPIENTS, eligible.size()));
		List<Candidate> overflow = eligible.subList(selected.size(), eligible.size());
		return new CandidateResult(List.copyOf(selected), List.copyOf(overflow), excluded, denied, noAccess);
	}

	/** What members of this server follow and a message could be about (P68), most-followed first. Never says who. */
	public record FollowedInterest(String key, String label, List<String> hints, int followers) {
	}

	public List<FollowedInterest> interests(long guildId) {
		return indexes.get(guildId).interests.values().stream()
				.map(i -> new FollowedInterest(i.key(), i.label(), List.copyOf(i.hints()), i.users().size()))
				.sorted(Comparator.comparingInt(FollowedInterest::followers).reversed().thenComparing(FollowedInterest::key))
				.toList();
	}

	/** Every part of the rule that is set must match (V-RULE-06). Threads count as their parent channel. */
	static boolean matches(app.attention.profile.CustomRule r, Set<String> phraseHits, boolean topicHit, CandidateInput in) {
		boolean phrases = r.phrases().isEmpty() || (r.allPhrases() ? phraseHits.containsAll(r.phrases()) : !phraseHits.isEmpty());
		boolean topics = r.topics().isEmpty() || topicHit;
		boolean type = r.eventTypes().isEmpty() || (in.eventType() != null && r.eventTypes().contains(in.eventType()));
		boolean channel = r.channels().isEmpty() || r.channels().contains(in.channelId());
		return phrases && topics && type && channel;
	}

	private static void add(Map<Long, List<Candidate.Match>> found, long user, Reason reason, String detail) {
		found.computeIfAbsent(user, u -> new ArrayList<>()).add(new Candidate.Match(reason, detail));
	}
}
