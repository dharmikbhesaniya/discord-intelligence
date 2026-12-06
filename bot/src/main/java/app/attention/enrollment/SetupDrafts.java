package app.attention.enrollment;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Choices made in the /attention setup menu before "Save" (Discord sends each menu separately).
 * Kept in memory for 10 minutes (V-INT-03). Single-instance V1; move to Redis only if the bot is scaled out.
 */
@Component
class SetupDrafts {

	static final Duration TTL = Duration.ofMinutes(10);

	record Key(long guildId, long userId) {
	}

	record Draft(Set<String> topics, Set<String> eventTypes, Enrollment.DeliveryMode mode, Instant updated) {

		Draft with(Set<String> t, Set<String> e, Enrollment.DeliveryMode m, Instant now) {
			return new Draft(t == null ? topics : t, e == null ? eventTypes : e, m == null ? mode : m, now);
		}
	}

	private final Map<Key, Draft> drafts = new ConcurrentHashMap<>();
	private final Clock clock;

	SetupDrafts() {
		this(Clock.systemUTC());
	}

	SetupDrafts(Clock clock) {
		this.clock = clock;
	}

	Draft update(Key key, Set<String> topics, Set<String> eventTypes, Enrollment.DeliveryMode mode) {
		Instant now = clock.instant();
		drafts.values().removeIf(d -> d.updated().plus(TTL).isBefore(now));
		return drafts.compute(key, (k, old) -> (old == null || old.updated().plus(TTL).isBefore(now)
				? new Draft(Set.of(), Set.of(), Enrollment.DeliveryMode.IMMEDIATE, now) : old).with(topics, eventTypes, mode, now));
	}

	/** Returns and removes the draft; null when it never existed or expired. */
	Draft take(Key key) {
		Draft d = drafts.remove(key);
		return d == null || d.updated().plus(TTL).isBefore(clock.instant()) ? null : d;
	}
}
