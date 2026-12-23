package app.attention.delivery;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Puts IMMEDIATE decisions in the transactional outbox (blueprint §6.8) and wakes the dispatcher after commit. */
@Service
public class DeliveryService {

	private final DeliveryOutboxRepository outbox;
	private final Dispatcher dispatcher;

	DeliveryService(DeliveryOutboxRepository outbox, Dispatcher dispatcher) {
		this.outbox = outbox;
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
		return outbox.findFirstByDecisionIdOrderByCreatedAtDesc(decisionId).map(DeliveryOutboxEntity::toStatus);
	}

	/** Idempotent (V-DLV-01): the same event revision is never queued twice for the same member. */
	public void enqueue(UUID decisionId, UUID eventId, long guildId, long userId, int priority, String kind) {
		enqueue(decisionId, eventId, guildId, userId, priority, kind, java.time.Duration.ZERO);
	}

	/** @param delay how long the DM waits before it may be sent (DEV-19: later batches of a large fan-out) */
	public void enqueue(UUID decisionId, UUID eventId, long guildId, long userId, int priority, String kind, java.time.Duration delay) {
		outbox.insertIfAbsent(decisionId, guildId, userId, priority, key(eventId, userId), kind, (double) delay.toSeconds());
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
		return outbox.cancelSuperseded(messageId, newEventId);
	}

	/** Members who were already sent a DM about any revision of this message. */
	public java.util.Set<Long> notifiedAbout(long messageId) {
		return new java.util.HashSet<>(outbox.notifiedAbout(messageId));
	}

	/** F6: the source was deleted; cancel everything not yet sent. */
	@org.springframework.context.event.EventListener
	void on(app.attention.events.MessageDeleted e) {
		outbox.cancelForDeletedMessage(e.messageId());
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
