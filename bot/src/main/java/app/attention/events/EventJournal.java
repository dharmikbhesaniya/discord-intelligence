package app.attention.events;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The message journal: one row per message revision (blueprint §6.1, F5, F6). Idempotent: replays and
 * duplicate gateway events never create a second row (V-ING-07); older edits never overwrite newer ones
 * (V-ING-08).
 */
@Component
class EventJournal {

	static final String CREATE = "CREATE", EDIT = "EDIT", DELETE = "DELETE";
	private static final int FIRST_REVISION = 1;

	private final SourceEventRepository events;
	private final ContentCipher cipher;
	private final JsonMapper json = JsonMapper.builder().build();

	EventJournal(SourceEventRepository events, ContentCipher cipher) {
		this.events = events;
		this.cipher = cipher;
	}

	/** Revision 1. Returns the new event id, or empty if this message was already journaled. */
	@Transactional
	public Optional<UUID> create(IncomingMessage m, boolean storeContent, int contentTtlHours) {
		return insert(m, FIRST_REVISION, CREATE, storeContent, contentTtlHours);
	}

	/**
	 * A new revision for an edited message. Skipped when the message is unknown (posted before the bot saw it),
	 * deleted, the edit is not newer than the stored one, or the text did not change.
	 */
	@Transactional
	public Optional<UUID> edit(IncomingMessage m, boolean storeContent, int contentTtlHours) {
		Optional<SourceEventEntity> latest = events.findFirstByMessageIdOrderByRevisionDesc(m.messageId());
		if (latest.isEmpty() || latest.get().op().equals(DELETE)) {
			return Optional.empty();
		}
		SourceEventEntity l = latest.get();
		if (m.editedAt() != null && l.editedAt() != null && !m.editedAt().isAfter(l.editedAt())) {
			return Optional.empty();                                          // V-ING-08 stale
		}
		if (storeContent && l.contentHash() != null
				&& Arrays.equals(l.contentHash(), cipher.hash(ContentNormalizer.normalize(m.content())))) {
			return Optional.empty();                                          // F5: text unchanged
		}
		return insert(m, l.revision() + 1, EDIT, storeContent, contentTtlHours);
	}

	/** F6: wipe the text of every revision now and record a DELETE revision. Returns false if unknown or already deleted. */
	@Transactional
	public boolean delete(long messageId) {
		Optional<SourceEventEntity> latest = events.findFirstByMessageIdOrderByRevisionDesc(messageId);
		if (latest.isEmpty() || latest.get().op().equals(DELETE)) {
			return false;
		}
		int revision = latest.get().revision();
		events.wipeText(messageId);
		events.insertDeleteRevision(messageId, revision);
		return true;
	}

	public boolean hasText(long messageId) {
		return events.existsByMessageIdAndContentHashIsNotNullAndContentEncIsNotNull(messageId);
	}

	public boolean exists(long messageId) {
		return events.existsByMessageId(messageId);
	}

	public Optional<Long> guildOf(long messageId) {
		return events.guildOf(messageId);
	}

	public int revisionOf(UUID eventId) {
		return events.revisionOf(eventId).orElseThrow();
	}

	/** Deletes revisions older than the retention period (whole messages only). Returns rows deleted. */
	public int deleteOlderThan(long guildId, int retentionDays) {
		return events.deleteOlderThan(guildId, retentionDays);
	}

	/** V-PRIV-02: remove text whose time is up. Returns the number of revisions cleared. */
	public int purgeExpiredContent() {
		return events.purgeExpiredContent();
	}

	/** Newest message journaled directly in a channel (not in its threads); used to catch up after downtime (F15). */
	public Optional<Long> lastMessageId(long channelId) {
		return events.lastMessageId(channelId);
	}

	/** Decrypted text of one revision, if still stored. For the understanding stage (M5) and tests. */
	public Optional<String> content(UUID eventId) {
		return events.contentOf(eventId).map(cipher::decrypt);
	}

	private Optional<UUID> insert(IncomingMessage m, int revision, String op, boolean storeContent, int ttlHours) {
		String text = ContentNormalizer.normalize(m.content());
		boolean keepText = storeContent && ttlHours > 0 && !text.isEmpty();
		OffsetDateTime expires = keepText ? OffsetDateTime.now(ZoneOffset.UTC).plus(Duration.ofHours(ttlHours)) : null;
		Map<String, Object> mentions = Map.of(
				"users", m.mentionedUsers().stream().map(String::valueOf).toList(),
				"roles", m.mentionedRoles().stream().map(String::valueOf).toList(),
				"everyone", m.mentionsEveryone());
		return events.insertRevision(m.guildId(), m.channelId(), m.threadId(), m.messageId(), revision, op, m.origin().name(),
				m.authorId(), m.authorIsBot() || m.webhookId() != null, m.createdAt(), m.editedAt(),
				keepText ? cipher.encrypt(text) : null, storeContent ? cipher.hash(text) : null, expires,
				json.writeValueAsString(mentions), m.replyToMessageId(), m.attachments(), m.embeds());
	}
}
