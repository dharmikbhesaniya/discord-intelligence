package app.attention.candidates;

import java.util.List;
import java.util.Set;

/**
 * What candidate generation needs from a message. {@code text} is the normalized message text (may be empty);
 * {@code eventType} comes from understanding (null if not known yet); {@code meaning} holds the keys of interests the
 * optional AI matched by meaning (P68; empty without AI).
 */
public record CandidateInput(long guildId, long channelId, Long threadId, long authorId, String text,
		List<Long> mentionedUsers, List<Long> mentionedRoles, boolean mentionsEveryone, String eventType, Set<String> meaning) {

	public CandidateInput(long guildId, long channelId, Long threadId, long authorId, String text, List<Long> mentionedUsers,
			List<Long> mentionedRoles, boolean mentionsEveryone, String eventType) {
		this(guildId, channelId, threadId, authorId, text, mentionedUsers, mentionedRoles, mentionsEveryone, eventType, Set.of());
	}

	public CandidateInput(long guildId, long channelId, Long threadId, long authorId, String text, List<Long> mentionedUsers,
			List<Long> mentionedRoles, boolean mentionsEveryone) {
		this(guildId, channelId, threadId, authorId, text, mentionedUsers, mentionedRoles, mentionsEveryone, null);
	}
}
