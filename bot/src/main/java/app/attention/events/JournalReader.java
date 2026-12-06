package app.attention.events;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read access to the journal for later stages (pipeline, dispatcher), so they never touch its table directly. */
@Component
public class JournalReader {

	private final JdbcClient jdbc;
	private final ContentCipher cipher;
	private final JsonMapper json = JsonMapper.builder().build();

	JournalReader(JdbcClient jdbc, ContentCipher cipher) {
		this.jdbc = jdbc;
		this.cipher = cipher;
	}

	public Optional<JournaledMessage> find(UUID eventId) {
		return jdbc.sql("""
				select event_id, guild_id, channel_id, thread_id, message_id, revision, op, origin, author_id, created_at,
				       content_enc, mentions::text
				from source_event where event_id = ?""")
				.param(eventId)
				.query((rs, i) -> {
					byte[] enc = rs.getBytes(11);
					JsonNode m = json.readTree(rs.getString(12));
					return new JournaledMessage(rs.getObject(1, UUID.class), rs.getLong(2), rs.getLong(3),
							(Long) rs.getObject(4), rs.getLong(5), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getLong(9),
							rs.getObject(10, OffsetDateTime.class), enc == null ? null : cipher.decrypt(enc),
							ids(m.get("users")), ids(m.get("roles")), m.has("everyone") && m.get("everyone").asBoolean());
				})
				.optional();
	}

	/** Revisions not processed yet, oldest first (the pipeline sweeper). */
	public List<UUID> unprocessed(int limit) {
		return jdbc.sql("select event_id from source_event where processed_at is null order by received_at limit ?")
				.param(limit).query(UUID.class).list();
	}

	/** Records understanding results; returns false if another worker already processed this revision. */
	public boolean markProcessed(UUID eventId, String signalsJson, UUID clusterId) {
		return jdbc.sql("update source_event set processed_at = now(), signals = ?::jsonb, cluster_id = ? where event_id = ? and processed_at is null")
				.params(signalsJson, clusterId, eventId).update() == 1;
	}

	/** V-DLV-02: true if the message has a DELETE revision. */
	public boolean isDeleted(long messageId) {
		return jdbc.sql("select exists (select 1 from source_event where message_id = ? and op = 'DELETE')")
				.param(messageId).query(Boolean.class).single();
	}

	private static List<Long> ids(JsonNode arr) {
		List<Long> out = new ArrayList<>();
		if (arr != null) {
			arr.forEach(n -> out.add(Long.parseLong(n.asString())));
		}
		return out;
	}
}
