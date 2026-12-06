package app.attention.candidates;

import java.util.List;

/** What candidate generation needs from a message. {@code text} is the normalized message text (may be empty). */
public record CandidateInput(long guildId, long channelId, Long threadId, long authorId, String text,
		List<Long> mentionedUsers, List<Long> mentionedRoles, boolean mentionsEveryone) {
}
