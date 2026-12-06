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

	/** Idempotent (V-DLV-01): the same event revision is never queued twice for the same member. */
	public void enqueue(UUID decisionId, UUID eventId, long guildId, long userId, int priority) {
		jdbc.sql("""
				insert into delivery_outbox (decision_id, guild_id, user_id, priority, status, idempotency_key)
				values (?, ?, ?, ?, 'PENDING', ?) on conflict (idempotency_key) do nothing""")
				.params(decisionId, guildId, userId, priority, key(eventId, userId)).update();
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

	static byte[] key(UUID eventId, long userId) {
		try {
			return MessageDigest.getInstance("SHA-256").digest((eventId + "|" + userId + "|DM").getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
