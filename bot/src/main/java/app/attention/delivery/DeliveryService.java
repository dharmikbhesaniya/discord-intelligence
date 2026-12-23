package app.attention.delivery;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Puts IMMEDIATE decisions in the transactional outbox (blueprint §6.8) and wakes the dispatcher after commit. */
@Service
public class DeliveryService {

	private final JdbcClient jdbc;
	private final Dispatcher dispatcher;

	DeliveryService(JdbcClient jdbc, Dispatcher dispatcher) {
		this.jdbc = jdbc;
		this.dispatcher = dispatcher;
	}

	/**
	 * DEV-23: what happened to the DM for a decision, for "Why?".
	 *
	 * @param status    PENDING, SENDING, SENT, CANCELLED, FAILED_DM_CLOSED or DEAD
	 * @param lastError why it was cancelled or failed (e.g. RESOLVED_BEFORE_SEND), or null
	 * @param combined  it went out inside another alert's DM (P59)
	 */
	public record DeliveryStatus(String status, String lastError, boolean combined) {
	}

	/** The newest DM attempt for this decision, if one was queued. */
	public java.util.Optional<DeliveryStatus> status(UUID decisionId) {
		return jdbc.sql("""
				select status, last_error, combined_into is not null from delivery_outbox
				where decision_id = ? order by created_at desc limit 1""")
				.param(decisionId).query((rs, i) -> new DeliveryStatus(rs.getString(1), rs.getString(2), rs.getBoolean(3))).optional();
	}

	/** Idempotent (V-DLV-01): the same event revision is never queued twice for the same member. */
	public void enqueue(UUID decisionId, UUID eventId, long guildId, long userId, int priority, String kind) {
		enqueue(decisionId, eventId, guildId, userId, priority, kind, java.time.Duration.ZERO);
	}

	/** @param delay how long the DM waits before it may be sent (DEV-19: later batches of a large fan-out) */
	public void enqueue(UUID decisionId, UUID eventId, long guildId, long userId, int priority, String kind, java.time.Duration delay) {
		jdbc.sql("""
				insert into delivery_outbox (decision_id, guild_id, user_id, priority, status, idempotency_key, kind, next_attempt_at)
				values (?, ?, ?, ?, 'PENDING', ?, ?, now() + make_interval(secs => ?)) on conflict (idempotency_key) do nothing""")
				.params(decisionId, guildId, userId, priority, key(eventId, userId), kind, (double) delay.toSeconds()).update();
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					dispatcher.wake();
				}
			});
		}
		else {
			dispatcher.wake();
		}
	}

	/** F5: cancel unsent DMs about older revisions of an edited message. Returns how many were cancelled. */
	public int cancelSuperseded(long messageId, UUID newEventId) {
		return jdbc.sql("""
				update delivery_outbox set status = 'CANCELLED', last_error = 'SUPERSEDED'
				where status = 'PENDING' and decision_id in (
				    select d.decision_id from decision d join source_event s using (event_id)
				    where s.message_id = ? and s.event_id <> ?)""")
				.params(messageId, newEventId).update();
	}

	/** Members who were already sent a DM about any revision of this message. */
	public java.util.Set<Long> notifiedAbout(long messageId) {
		return new java.util.HashSet<>(jdbc.sql("""
				select o.user_id from delivery_outbox o join decision d using (decision_id) join source_event s using (event_id)
				where s.message_id = ? and o.status = 'SENT'""").param(messageId).query(Long.class).list());
	}

	/** F6: the source was deleted; cancel everything not yet sent. */
	@org.springframework.context.event.EventListener
	void on(app.attention.events.MessageDeleted e) {
		jdbc.sql("""
				update delivery_outbox set status = 'CANCELLED', last_error = 'SOURCE_DELETED'
				where status = 'PENDING' and decision_id in (
				    select d.decision_id from decision d join source_event s using (event_id) where s.message_id = ?)""")
				.param(e.messageId()).update();
	}

	static byte[] key(UUID eventId, long userId) {
		try {
			return MessageDigest.getInstance("SHA-256").digest((eventId + "|" + userId + "|DM").getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
