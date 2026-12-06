package app.attention.enrollment;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.discordadapter.MemberCacheFilter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * In-memory set of opted-in members per server. JDA asks it for every member it sees, so it must be fast.
 * Changes apply immediately through {@link EnrollmentChanged}; each server's set is also reloaded from the
 * database at least every {@link #MAX_AGE}, so a change made without an event can't leave it wrong for long.
 */
@Component
public class OptedInMembers implements MemberCacheFilter {

	static final Duration MAX_AGE = Duration.ofMinutes(5);

	private record Entry(Set<Long> members, Instant loadedAt) {
	}

	private final JdbcClient jdbc;
	private final Clock clock;
	private final Map<Long, Entry> byGuild = new ConcurrentHashMap<>();

	OptedInMembers(JdbcClient jdbc) {
		this.jdbc = jdbc;
		this.clock = Clock.systemUTC();
	}

	/** Opted-in (not paused, not left) members of a server. */
	public Set<Long> of(long guildId) {
		return Set.copyOf(entry(guildId).members());
	}

	@Override
	public boolean shouldCache(long guildId, long userId) {
		return entry(guildId).members().contains(userId);
	}

	@org.springframework.context.event.EventListener
	void on(app.attention.guild.GuildPurged e) {
		byGuild.remove(e.guildId());
	}

	/** Forget everything cached; the next lookup reloads from the database (tests, bulk data changes). */
	public void clear() {
		byGuild.clear();
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	void on(EnrollmentChanged e) {
		Set<Long> members = entry(e.guildId()).members();
		if (e.active()) {
			members.add(e.userId());
		}
		else {
			members.remove(e.userId());
		}
	}

	private Entry entry(long guildId) {
		Instant now = clock.instant();
		return byGuild.compute(guildId, (g, old) -> old != null && old.loadedAt().plus(MAX_AGE).isAfter(now) ? old : new Entry(load(g), now));
	}

	private Set<Long> load(long guildId) {
		Set<Long> set = ConcurrentHashMap.newKeySet();
		set.addAll(jdbc.sql("select user_id from member_enrollment where guild_id = ? and status = 'OPTED_IN'")
				.param(guildId).query(Long.class).list());
		return set;
	}
}
