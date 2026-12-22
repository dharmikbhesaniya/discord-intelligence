package app.attention.authorization;

import java.util.Set;

/**
 * Can this member see where a message was posted, right now? Backed by Discord's own permission state
 * (never reimplemented here). Used before ranking (auth #1) and again before delivery and on read (auth #2, #3).
 */
public interface MemberAccess {

	/**
	 * @param channelId the channel (thread parent for thread messages)
	 * @param threadId  the thread, or null for a top-level message
	 */
	Access canView(long guildId, long userId, long channelId, Long threadId);

	/** Role ids of a member, for role-mention candidates. Empty when the member is unknown. */
	Set<Long> roleIds(long guildId, long userId);

	/** Current source privacy; unknown cannot establish public visibility. */
	default java.util.Optional<Boolean> sourcePrivate(long guildId, long channelId, Long threadId) {
		return java.util.Optional.empty();
	}

	/** A channel's name for summaries shown to members who can't open it (shared alerts, P64). */
	default java.util.Optional<String> channelName(long guildId, long channelId) {
		return java.util.Optional.empty();
	}
}
