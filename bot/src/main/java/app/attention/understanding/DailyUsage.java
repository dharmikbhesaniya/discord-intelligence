package app.attention.understanding;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * DEV-18 (R-AI-19, R-AI-20): AI calls made per UTC day, per job, both across all servers (guild 0) and per server. Kept in
 * the database, so a restart doesn't hand out a fresh day's budget; unit tests use the in-memory form.
 */
@Component
class DailyUsage {

	enum Taken { OK, DAILY_LIMIT, SERVER_DAILY_LIMIT }

	/** The row that counts across all servers; Discord ids are never 0. */
	static final long ALL_SERVERS = 0;

	private final JdbcClient jdbc;
	private final Map<String, Integer> memory = new ConcurrentHashMap<>();

	@Autowired
	DailyUsage(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** In memory only (unit tests). */
	DailyUsage() {
		this.jdbc = null;
	}

	/** Takes one unit from the server's share and from the shared ceiling, or neither. */
	Taken take(LocalDate day, ModelGate.Quota quota, long guildId, int limit, int serverLimit) {
		if (!increment(day, quota, guildId, serverLimit)) {
			return Taken.SERVER_DAILY_LIMIT;
		}
		if (!increment(day, quota, ALL_SERVERS, limit)) {
			decrement(day, quota, guildId);
			return Taken.DAILY_LIMIT;
		}
		return Taken.OK;
	}

	/** A unit taken for a call that was then not made. */
	void giveBack(LocalDate day, ModelGate.Quota quota, long guildId) {
		decrement(day, quota, guildId);
		decrement(day, quota, ALL_SERVERS);
	}

	void reset() {
		memory.clear();
		if (jdbc != null) {
			jdbc.sql("delete from model_daily_usage").update();
		}
	}

	/** Adds one unless the count is already at the limit; one statement, so two bot instances can't both pass. */
	private boolean increment(LocalDate day, ModelGate.Quota quota, long guildId, int limit) {
		if (limit <= 0) {
			return false;
		}
		if (jdbc == null) {
			boolean[] ok = { false };
			memory.compute(key(day, quota, guildId), (k, used) -> {
				int u = used == null ? 0 : used;
				ok[0] = u < limit;
				return ok[0] ? u + 1 : u;
			});
			return ok[0];
		}
		return jdbc.sql("""
				insert into model_daily_usage (day, quota, guild_id, used) values (:day, :quota, :guild, 1)
				on conflict (day, quota, guild_id) do update set used = model_daily_usage.used + 1
				where model_daily_usage.used < :limit""")
				.param("day", day).param("quota", quota.name()).param("guild", guildId).param("limit", limit).update() == 1;
	}

	private void decrement(LocalDate day, ModelGate.Quota quota, long guildId) {
		if (jdbc == null) {
			memory.computeIfPresent(key(day, quota, guildId), (k, used) -> Math.max(0, used - 1));
			return;
		}
		jdbc.sql("update model_daily_usage set used = used - 1 where day = :day and quota = :quota and guild_id = :guild and used > 0")
				.param("day", day).param("quota", quota.name()).param("guild", guildId).update();
	}

	private static String key(LocalDate day, ModelGate.Quota quota, long guildId) {
		return day + ":" + quota + ":" + guildId;
	}
}
