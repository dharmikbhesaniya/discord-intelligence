package app.attention;

import java.util.HashSet;
import java.util.Set;

import app.attention.authorization.Access;
import app.attention.authorization.MemberAccess;

/** Fixture permission matrix, plus the ability to revoke a member's access mid-test. */
public class SwitchableAccess implements MemberAccess {

	private final FixtureGuild fixture;
	private final Set<Long> revoked = new HashSet<>();
	/** Load tests: synthetic members not in the fixture can see everything. */
	public volatile boolean allowUnknownMembers = false;
	/** Threads known to be public (DEV-04); every other thread is private or unknown. */
	public final Set<Long> publicThreads = java.util.concurrent.ConcurrentHashMap.newKeySet();
	/** Channels marked age-restricted (NSFW) in Discord. */
	public final Set<Long> ageRestricted = java.util.concurrent.ConcurrentHashMap.newKeySet();

	public SwitchableAccess(FixtureGuild fixture) {
		this.fixture = fixture;
	}

	public synchronized void revoke(long userId) {
		revoked.add(userId);
	}

	public synchronized void reset() {
		revoked.clear();
		publicThreads.clear();
		ageRestricted.clear();
		allowUnknownMembers = false;
	}

	@Override
	public synchronized Access canView(long guildId, long userId, long channelId, Long threadId) {
		if (revoked.contains(userId)) {
			return Access.DENIED;
		}
		Access a = fixture.canView(guildId, userId, channelId, threadId);
		return a == Access.UNKNOWN && allowUnknownMembers ? Access.ALLOWED : a;
	}

	@Override
	public java.util.Optional<Boolean> sourcePrivate(long guildId, long channelId, Long threadId) {
		return fixture.sourcePrivate(guildId, channelId, threadId);
	}

	@Override
	public java.util.Optional<Boolean> threadPublic(long guildId, long threadId) {
		return publicThreads.contains(threadId) ? java.util.Optional.of(true) : java.util.Optional.empty();
	}

	@Override
	public Set<Long> roleIds(long guildId, long userId) {
		return new HashSet<>(fixture.roleIds(guildId, userId));
	}

	@Override
	public java.util.Optional<Boolean> ageRestricted(long guildId, long channelId) {
		return java.util.Optional.of(ageRestricted.contains(channelId));
	}
}
