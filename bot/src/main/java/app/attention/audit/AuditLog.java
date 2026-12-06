package app.attention.audit;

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
}
