package app.attention.audit;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * V-CFG-06: every configuration change writes one audit row. Callers run it inside their own
 * transaction, so a change and its audit entry commit together. Details hold ids and counts only,
 * never message content (V-PRIV-01).
 */
@Component
public class AuditLog {

	public record Entry(long id, long guildId, long actorId, String action, String details, OffsetDateTime at) {
	}

	private final JdbcClient jdbc;
	private final JsonMapper json = JsonMapper.builder().build();

	AuditLog(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void record(long guildId, long actorId, String action, Map<String, ?> details) {
		jdbc.sql("insert into audit_log (guild_id, actor_id, action, details) values (?, ?, ?, ?::jsonb)")
				.params(guildId, actorId, action, json.writeValueAsString(details))
				.update();
	}

	/** Recent configuration audit entries for one server (ids and counts only, never message text). */
	public List<Entry> recent(long guildId, int limit) {
		int bounded = Math.max(1, Math.min(100, limit));
		return jdbc.sql("select id, guild_id, actor_id, action, details::text, at from audit_log where guild_id = ? order by at desc, id desc limit ?")
				.params(guildId, bounded)
				.query((rs, i) -> new Entry(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5),
						rs.getObject(6, OffsetDateTime.class)))
				.list();
	}
}
