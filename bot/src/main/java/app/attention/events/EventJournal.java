package app.attention.events;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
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

	private final JdbcClient jdbc;
	private final ContentCipher cipher;
	private final JsonMapper json = JsonMapper.builder().build();

	EventJournal(JdbcClient jdbc, ContentCipher cipher) {
		this.jdbc = jdbc;
		this.cipher = cipher;
	}

	/** Revision 1. Returns the new event id, or empty if this message was already journaled. */
	@Transactional
	public Optional<UUID> create(IncomingMessage m, boolean storeContent, int contentTtlHours) {
		return insert(m, 1, "CREATE", storeContent, contentTtlHours);
	}

	/**
	 * A new revision for an edited message. Skipped when the message is unknown (posted before the bot saw it),
	 * deleted, the edit is not newer than the stored one, or the text did not change.
	 */
	@Transactional
	public Optional<UUID> edit(IncomingMessage m, boolean storeContent, int contentTtlHours) {
		Optional<Latest> latest = latest(m.messageId());
		if (latest.isEmpty() || latest.get().op().equals("DELETE")) {
			return Optional.empty();
		}
		Latest l = latest.get();
		if (m.editedAt() != null && l.editedAt() != null && !m.editedAt().isAfter(l.editedAt())) {
			return Optional.empty();                                          // V-ING-08 stale
		}
		if (storeContent && l.contentHash() != null
				&& Arrays.equals(l.contentHash(), cipher.hash(ContentNormalizer.normalize(m.content())))) {
			return Optional.empty();                                          // F5: text unchanged
		}
		return insert(m, l.revision() + 1, "EDIT", storeContent, contentTtlHours);
	}

	/** F6: wipe the text of every revision now and record a DELETE revision. Returns false if unknown or already deleted. */
	@Transactional
	public boolean delete(long messageId) {
		Optional<Latest> latest = latest(messageId);
		if (latest.isEmpty() || latest.get().op().equals("DELETE")) {
			return false;
		}
		jdbc.sql("update source_event set content_enc = null, content_expires_at = null where message_id = ?").param(messageId).update();
		jdbc.sql("""
				insert into source_event (guild_id, channel_id, thread_id, message_id, revision, op, origin, author_id,
				    author_is_bot, created_at, mentions, reply_to_message_id)
				select guild_id, channel_id, thread_id, message_id, revision + 1, 'DELETE', origin, author_id,
				    author_is_bot, created_at, '{}', null
				from source_event where message_id = ? and revision = ?
				on conflict (message_id, revision) do nothing""")
				.params(messageId, latest.get().revision()).update();
		return true;
	}

	public boolean hasText(long messageId) {
		return jdbc.sql("select exists (select 1 from source_event where message_id = ? and content_hash is not null and content_enc is not null)")
				.param(messageId).query(Boolean.class).single();
	}

	public boolean exists(long messageId) {
		return jdbc.sql("select exists (select 1 from source_event where message_id = ?)").param(messageId).query(Boolean.class).single();
	}

	public Optional<Long> guildOf(long messageId) {
		return jdbc.sql("select guild_id from source_event where message_id = ? limit 1").param(messageId).query(Long.class).optional();
	}

	public int revisionOf(UUID eventId) {
		return jdbc.sql("select revision from source_event where event_id = ?").param(eventId).query(Integer.class).single();
	}

	/** Deletes revisions older than the retention period (whole messages only). Returns rows deleted. */
	public int deleteOlderThan(long guildId, int retentionDays) {
		return jdbc.sql("""
				delete from source_event where message_id in (
				    select message_id from source_event where guild_id = ? group by message_id
				    having max(received_at) < now() - make_interval(days => ?))""")
				.params(guildId, retentionDays).update();
	}

	/** V-PRIV-02: remove text whose time is up. Returns the number of revisions cleared. */
	public int purgeExpiredContent() {
		return jdbc.sql("update source_event set content_enc = null where content_enc is not null and content_expires_at <= now()")
				.update();
	}

	/** Newest message journaled directly in a channel (not in its threads); used to catch up after downtime (F15). */
	public Optional<Long> lastMessageId(long channelId) {
		return jdbc.sql("select max(message_id) from source_event where channel_id = ? and thread_id is null")
				.param(channelId).query(Long.class).optional();
	}

	/** Decrypted text of one revision, if still stored. For the understanding stage (M5) and tests. */
	public Optional<String> content(UUID eventId) {
		return jdbc.sql("select content_enc from source_event where event_id = ? and content_enc is not null")
				.param(eventId).query(byte[].class).optional().map(cipher::decrypt);
	}

	private Optional<UUID> insert(IncomingMessage m, int revision, String op, boolean storeContent, int ttlHours) {
		String text = ContentNormalizer.normalize(m.content());
		boolean keepText = storeContent && ttlHours > 0 && !text.isEmpty();
		OffsetDateTime expires = keepText ? OffsetDateTime.now(ZoneOffset.UTC).plus(Duration.ofHours(ttlHours)) : null;
		Map<String, Object> mentions = Map.of(
				"users", m.mentionedUsers().stream().map(String::valueOf).toList(),
				"roles", m.mentionedRoles().stream().map(String::valueOf).toList(),
				"everyone", m.mentionsEveryone());
		return jdbc.sql("""
				insert into source_event (guild_id, channel_id, thread_id, message_id, revision, op, origin, author_id,
				    author_is_bot, created_at, edited_at, content_enc, content_hash, content_expires_at, mentions,
				    reply_to_message_id, attachments, embeds)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)
				on conflict (message_id, revision) do nothing
				returning event_id""")
				.params(m.guildId(), m.channelId(), m.threadId(), m.messageId(), revision, op, m.origin().name(), m.authorId(),
						m.authorIsBot() || m.webhookId() != null, m.createdAt(), m.editedAt(),
						keepText ? cipher.encrypt(text) : null, storeContent ? cipher.hash(text) : null, expires,
						json.writeValueAsString(mentions), m.replyToMessageId(), m.attachments(), m.embeds())
				.query(UUID.class).optional();
	}

	private Optional<Latest> latest(long messageId) {
		return jdbc.sql("""
				select revision, op, edited_at, content_hash from source_event
				where message_id = ? order by revision desc limit 1""")
				.param(messageId)
				.query((rs, i) -> new Latest(rs.getInt(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class), rs.getBytes(4)))
				.optional();
	}

	private record Latest(int revision, String op, OffsetDateTime editedAt, byte[] contentHash) {
	}
}
