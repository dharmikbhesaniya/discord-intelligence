package app.attention.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read access to the journal for later stages (pipeline, dispatcher), so they never touch its table directly. */
@Component
public class JournalReader {

	/** Event types whose earlier revision counts as severe when an edit is judged. */
	private static final List<String> SEVERE_TYPES = List.of("INCIDENT", "SECURITY_ALERT");

	private final SourceEventRepository events;
	private final ContentCipher cipher;
	private final JsonMapper json = JsonMapper.builder().build();

	JournalReader(SourceEventRepository events, ContentCipher cipher) {
		this.events = events;
		this.cipher = cipher;
	}

	public Optional<JournaledMessage> find(UUID eventId) {
		return events.findById(eventId).map(this::toMessage);
	}

	/** Revisions not processed yet, oldest first (the pipeline sweeper). */
	public List<UUID> unprocessed(int limit) {
		return events.unprocessed(PageRequest.of(0, limit));
	}

	/** Records understanding results; returns false if another worker already processed this revision. */
	public boolean markProcessed(UUID eventId, String signalsJson, UUID clusterId) {
		return events.markProcessed(eventId, signalsJson, clusterId) == 1;
	}

	/** Backlog for monitoring: revisions not processed yet, and expired text not purged yet (V-PRIV-02, must stay ~0). */
	public long unprocessedCount() {
		return events.countByProcessedAtIsNull();
	}

	public long expiredTextPending() {
		return events.expiredTextPending();
	}

	/** Urgency and type recorded for the previous revision of a message (edits), if it was processed. */
	public Optional<double[]> previousUrgencyAndSeverity(long messageId, int revision) {
		return events.previousSignals(messageId, revision)
				.map(p -> new double[] { p.getUrgency() == null ? 0 : p.getUrgency(), p.getEventType() != null && SEVERE_TYPES.contains(p.getEventType()) ? 1 : 0 });
	}

	/** DEV-26: the newest revision of each message in a cluster that wasn't deleted, oldest message first. */
	public List<JournaledMessage> clusterMessages(UUID clusterId) {
		List<UUID> ids = events.clusterEventIds(clusterId);
		List<JournaledMessage> out = new ArrayList<>();
		ids.forEach(id -> find(id).ifPresent(out::add));
		return out;
	}

	/** DEV-28: the newest revision of a message (a DELETE revision if it was deleted), if the bot has it. */
	public Optional<JournaledMessage> current(long messageId) {
		return events.findFirstByMessageIdOrderByRevisionDesc(messageId).map(this::toMessage);
	}

	/** V-DLV-02: true if the message has a DELETE revision. */
	public boolean isDeleted(long messageId) {
		return events.existsByMessageIdAndOp(messageId, EventJournal.DELETE);
	}

	/** True only for the newest observed revision (including deletion revisions). */
	public boolean isCurrentRevision(long messageId, int revision) {
		return events.maxRevision(messageId).map(max -> max == revision).orElse(false);
	}

	private JournaledMessage toMessage(SourceEventEntity s) {
		byte[] enc = s.contentEnc();
		JsonNode m = json.readTree(s.mentions());
		return new JournaledMessage(s.eventId(), s.guildId(), s.channelId(), s.threadId(), s.messageId(), s.revision(), s.op(), s.origin(),
				s.authorId(), s.createdAt(), enc == null ? null : cipher.decrypt(enc), ids(m.get("users")), ids(m.get("roles")),
				m.has("everyone") && m.get("everyone").asBoolean(), s.receivedAt());
	}

	private static List<Long> ids(JsonNode arr) {
		List<Long> out = new ArrayList<>();
		if (arr != null) {
			arr.forEach(n -> out.add(Long.parseLong(n.asString())));
		}
		return out;
	}
}
