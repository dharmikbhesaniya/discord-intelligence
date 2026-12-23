package app.attention.audit;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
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

	private final AuditLogRepository repo;
	private final JsonMapper json = JsonMapper.builder().build();

	AuditLog(AuditLogRepository repo) {
		this.repo = repo;
	}

	public void record(long guildId, long actorId, String action, Map<String, ?> details) {
		repo.saveAndFlush(new AuditLogEntity(guildId, actorId, action, json.writeValueAsString(details)));
	}

	/** Recent configuration audit entries for one server (ids and counts only, never message text). */
	public List<Entry> recent(long guildId, int limit) {
		int bounded = Math.max(1, Math.min(100, limit));
		return repo.recent(guildId, PageRequest.of(0, bounded)).stream().map(AuditLogEntity::toEntry).toList();
	}

	/** A purged server's audit entries go with it (F13). */
	public void deleteForGuild(long guildId) {
		repo.deleteForGuild(guildId);
	}
}
