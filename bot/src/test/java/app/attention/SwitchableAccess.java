package app.attention;

import java.util.HashSet;
import java.util.Set;

import app.attention.authorization.Access;
import app.attention.authorization.MemberAccess;

/** Fixture permission matrix, plus the ability to revoke a member's access mid-test. */
public class SwitchableAccess implements MemberAccess {

	private final FixtureGuild fixture;
	private final Set<Long> revoked = new HashSet<>();

	public SwitchableAccess(FixtureGuild fixture) {
		this.fixture = fixture;
	}

	public synchronized void revoke(long userId) {
		revoked.add(userId);
	}

	public synchronized void reset() {
		revoked.clear();
	}

	@Override
	public synchronized Access canView(long guildId, long userId, long channelId, Long threadId) {
		return revoked.contains(userId) ? Access.DENIED : fixture.canView(guildId, userId, channelId, threadId);
	}

	@Override
	public Set<Long> roleIds(long guildId, long userId) {
		return new HashSet<>(fixture.roleIds(guildId, userId));
	}
}
