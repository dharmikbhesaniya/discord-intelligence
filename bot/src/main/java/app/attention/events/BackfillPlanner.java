package app.attention.events;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

/** F15: after downtime, catch up only on recent messages after the last journaled one. Pure, for tests. */
final class BackfillPlanner {

	static final Duration MAX_AGE = Duration.ofHours(1);
	static final int MAX_MESSAGES_PER_CHANNEL = 100;

	private BackfillPlanner() {
	}

	static List<IncomingMessage> select(List<IncomingMessage> fetched, long lastJournaledMessageId, OffsetDateTime now) {
		OffsetDateTime cutoff = now.minus(MAX_AGE);
		return fetched.stream()
				.filter(m -> m.messageId() > lastJournaledMessageId)
				.filter(m -> !m.createdAt().isBefore(cutoff))
				.sorted(Comparator.comparingLong(IncomingMessage::messageId))
				.limit(MAX_MESSAGES_PER_CHANNEL)
				.map(m -> m.withOrigin(IncomingMessage.Origin.BACKFILL))
				.toList();
	}
}
