package app.attention.delivery;

import java.util.concurrent.atomic.AtomicLong;

import app.attention.events.JournalReader;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Backlog gauges for alerts (blueprint §13), refreshed every 15 s so a Prometheus scrape never queries the DB.
 * <ul>
 *   <li>attention.outbox.pending / attention.outbox.oldest_pending_seconds — DMs waiting to be sent</li>
 *   <li>attention.outbox.dead — dead-lettered deliveries (should stay ~0)</li>
 *   <li>attention.journal.unprocessed — messages not yet decided</li>
 *   <li>attention.privacy.expired_text_pending — text past its TTL still stored (V-PRIV-02, must be 0)</li>
 * </ul>
 */
@Component
class BacklogMetrics {

	private final DeliveryOutboxRepository outbox;
	private final JournalReader journal;
	private final AtomicLong pending = new AtomicLong(), oldest = new AtomicLong(), dead = new AtomicLong(),
			unprocessed = new AtomicLong(), expired = new AtomicLong();

	BacklogMetrics(DeliveryOutboxRepository outbox, JournalReader journal, MeterRegistry meters) {
		this.outbox = outbox;
		this.journal = journal;
		meters.gauge("attention.outbox.pending", pending);
		meters.gauge("attention.outbox.oldest_pending_seconds", oldest);
		meters.gauge("attention.outbox.dead", dead);
		meters.gauge("attention.journal.unprocessed", unprocessed);
		meters.gauge("attention.privacy.expired_text_pending", expired);
	}

	@Scheduled(fixedDelayString = "PT15S", initialDelayString = "PT5S")
	void refresh() {
		DeliveryOutboxRepository.Backlog backlog = outbox.backlog();
		pending.set(backlog.getPending());
		oldest.set(backlog.getOldestPendingSeconds());
		dead.set(backlog.getDead());
		unprocessed.set(journal.unprocessedCount());
		expired.set(journal.expiredTextPending());
	}
}
