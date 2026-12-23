package app.attention.understanding;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Every AI call goes through here: a per-server, per-feature budget (V-AI-07), one circuit breaker per provider (F14), so a
 * failing Jev doesn't stop the writer and the other way round, and a daily ceiling per job across all servers (P69), so
 * spend can't grow with traffic. DEV-18: those counts are kept in the database (a restart doesn't reset them), one server may
 * use only its share of each ceiling, and only a few calls per AI service run at once. Any failure is counted and turns into
 * "no answer".
 */
@Component
class ModelGate {

	private static final Logger log = LoggerFactory.getLogger(ModelGate.class);

	/** Daily ceilings: Jev understanding a message, Jev close calls, and the writer (summaries and drafts). */
	enum Quota { JEV, CLOSE_CALLS, WRITER }

	private final int perMinute;
	private final double perServerShare;
	private final int maxConcurrent;
	private final Map<Quota, Integer> limits = new EnumMap<>(Quota.class);
	private final DailyUsage usage;
	/** The day each job last logged that its limit was reached, so the warning is logged once a day. */
	private final Map<Quota, LocalDate> warned = new ConcurrentHashMap<>();
	/** The breakers' clock; tests move it. */
	java.time.Clock clock = java.time.Clock.systemUTC();
	/** Today in UTC; tests move it. */
	java.util.function.Supplier<LocalDate> today = () -> LocalDate.now(ZoneOffset.UTC);
	private final MeterRegistry meters;
	private final Map<String, Budget> budgets = new ConcurrentHashMap<>();
	private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();
	private final Map<String, Semaphore> inFlight = new ConcurrentHashMap<>();

	@Autowired
	ModelGate(ModelProperties props, MeterRegistry meters, DailyUsage usage) {
		this.perMinute = props.callsPerMinutePerGuild();
		this.perServerShare = props.governance().perServerShare();
		this.maxConcurrent = props.governance().maxConcurrent();
		this.meters = meters;
		this.usage = usage;
		limits.put(Quota.JEV, props.dailyLimits().jev());
		limits.put(Quota.CLOSE_CALLS, props.dailyLimits().closeCalls());
		limits.put(Quota.WRITER, props.dailyLimits().writer());
	}

	/** Daily counts in memory only (unit tests). */
	ModelGate(ModelProperties props, MeterRegistry meters) {
		this(props, meters, new DailyUsage());
	}

	/**
	 * @return the answer, or empty when over budget, the day's limit (shared or this server's share) is used up, too many
	 *         calls to this AI service are already running, the breaker is open, or the call failed
	 */
	<T> Optional<T> call(long guildId, String feature, String provider, Quota quota, Supplier<T> call) {
		if (!budgets.computeIfAbsent(guildId + ":" + feature, k -> new Budget(perMinute)).take()) {
			count(feature, "BUDGET");
			return Optional.empty();
		}
		// The day's unit is taken before the breaker is asked: a half-open breaker hands out one probe, and a probe that then
		// wasn't made would never be recorded, leaving the breaker stuck. A unit that ends up unused is given back.
		LocalDate day = today.get();
		int limit = limits.get(quota);
		DailyUsage.Taken taken = usage.take(day, quota, guildId, limit, serverLimit(limit));
		if (taken != DailyUsage.Taken.OK) {
			warnOnce(day, quota, taken, limit);
			count(feature, taken.name());
			return Optional.empty();
		}
		// DEV-18: a slow AI service can't tie up the bot's threads; beyond the limit the rules decide, nothing waits.
		Semaphore permits = inFlight.computeIfAbsent(provider, p -> new Semaphore(maxConcurrent));
		if (!permits.tryAcquire()) {
			usage.giveBack(day, quota, guildId);
			count(feature, "BUSY");
			return Optional.empty();
		}
		try {
			CircuitBreaker breaker = breaker(provider);
			if (!breaker.allow()) {
				usage.giveBack(day, quota, guildId);
				count(feature, "BREAKER_OPEN");
				return Optional.empty();
			}
			try {
				T answer = call.get();
				breaker.record(true);
				count(feature, "OK");
				return Optional.of(answer);
			}
			catch (DecisionModel.ModelUnavailable e) {
				breaker.record(false);
				count(feature, "FAILED");
				log.debug("AI {} unavailable ({}); using rules", feature, e.getMessage());
				return Optional.empty();
			}
			catch (RuntimeException e) {
				// Anything unexpected (a bad base URL, a client bug) is a failure too, never an error for the caller.
				breaker.record(false);
				count(feature, "FAILED");
				log.warn("AI {} failed unexpectedly ({}: {}); using rules", feature, e.getClass().getSimpleName(), e.getMessage());
				return Optional.empty();
			}
		}
		finally {
			permits.release();
		}
	}

	/** One server's share of a ceiling, at least one call. */
	private int serverLimit(int limit) {
		return Math.max(1, (int) Math.ceil(limit * perServerShare));
	}

	private void warnOnce(LocalDate day, Quota quota, DailyUsage.Taken taken, int limit) {
		if (taken == DailyUsage.Taken.DAILY_LIMIT && !day.equals(warned.put(quota, day))) {
			log.warn("AI daily limit reached for {} ({} calls); rules alone until 00:00 UTC", quota, limit);
		}
	}

	CircuitBreaker.State state(String provider) {
		return breaker(provider).state();
	}

	/** Tests reset the breakers, budgets and daily counts. */
	void reset() {
		breakers.values().forEach(CircuitBreaker::reset);
		budgets.clear();
		usage.reset();
		warned.clear();
	}

	private CircuitBreaker breaker(String provider) {
		return breakers.computeIfAbsent(provider, p -> {
			CircuitBreaker b = new CircuitBreaker(20, 10, 0.5, Duration.ofSeconds(30), clock);
			meters.gauge("attention.model.breaker_open", Tags.of("provider", p), b, x -> x.state() == CircuitBreaker.State.CLOSED ? 0 : 1);
			return b;
		});
	}

	private void count(String feature, String result) {
		meters.counter("attention.model.calls", "feature", feature, "result", result).increment();
	}

	/** Per-server token bucket refilled every minute. */
	private static final class Budget {
		private final int perMinute;
		private int left;
		private Instant windowStart = Instant.now();

		Budget(int perMinute) {
			this.perMinute = perMinute;
			this.left = perMinute;
		}

		synchronized boolean take() {
			Instant now = Instant.now();
			if (Duration.between(windowStart, now).toSeconds() >= 60) {
				windowStart = now;
				left = perMinute;
			}
			if (left <= 0) {
				return false;
			}
			left--;
			return true;
		}
	}
}
