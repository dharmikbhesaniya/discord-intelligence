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
 * their NEVER/IGNORE settings, the author, and anyone who cannot see the message (auth #1).
 */
@Service
public class CandidateEngine {

	public static final int CAP = 200;

	private final RuleIndexCache indexes;
	private final MemberAccess access;

	CandidateEngine(RuleIndexCache indexes, MemberAccess access) {
		this.indexes = indexes;
		this.access = access;
	}

	public CandidateResult candidates(CandidateInput in) {
		RuleIndex index = indexes.get(in.guildId());
		Map<Long, List<Candidate.Match>> found = new LinkedHashMap<>();
		Set<Long> muted = new HashSet<>();

		for (RuleIndex.Target t : index.phrases.scan(Tokens.of(in.text()))) {
			switch (t.kind()) {
				case MUTED -> muted.add(t.userId());
				case TOPIC -> add(found, t.userId(), Reason.TOPIC, t.label());
				case KEYWORD -> add(found, t.userId(), Reason.KEYWORD, t.label());
				case ALWAYS -> add(found, t.userId(), Reason.ALWAYS_KEYWORD, t.label());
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
		int excluded = 0;
		int denied = 0;
		List<Candidate> eligible = new ArrayList<>();
		for (var e : found.entrySet()) {
			long user = e.getKey();
			if (user == in.authorId()) {
				continue;                                                    // V-AUTH-05
			}
			if (muted.contains(user) || ignored.contains(user)) {
				excluded++;                                                  // V-DEC-03: NEVER beats everything
				continue;
			}
			if (!access.canView(in.guildId(), user, in.channelId(), in.threadId()).allowed()) {
				denied++;                                                    // V-AUTH-02..04
				continue;
			}
			eligible.add(new Candidate(user, List.copyOf(e.getValue())));
		}
		eligible.sort(Comparator.comparingDouble(Candidate::strength).reversed().thenComparingLong(Candidate::userId));
		List<Candidate> selected = eligible.subList(0, Math.min(CAP, eligible.size()));
		List<Candidate> overflow = eligible.subList(selected.size(), eligible.size());
		return new CandidateResult(List.copyOf(selected), List.copyOf(overflow), excluded, denied);
	}

	private static void add(Map<Long, List<Candidate.Match>> found, long user, Reason reason, String detail) {
		found.computeIfAbsent(user, u -> new ArrayList<>()).add(new Candidate.Match(reason, detail));
	}
}
