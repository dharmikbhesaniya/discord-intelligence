package app.attention.understanding;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Every AI call goes through here: a per-server, per-feature budget (V-AI-07), one circuit breaker per provider (F14), so a
 * failing Jev doesn't stop the writer and the other way round, and a daily ceiling per job across all servers (P69), so
 * spend can't grow with traffic. Any failure is counted and turns into "no answer".
 */
@Component
class ModelGate {

	private static final Logger log = LoggerFactory.getLogger(ModelGate.class);

	/** Daily ceilings: Jev understanding a message, Jev close calls, and the writer (summaries and drafts). */
	enum Quota { JEV, CLOSE_CALLS, WRITER }

	private final int perMinute;
	private final Map<Quota, Daily> daily = new EnumMap<>(Quota.class);
	/** The breakers' clock; tests move it. */
	java.time.Clock clock = java.time.Clock.systemUTC();
	/** Today in UTC; tests move it. */
	java.util.function.Supplier<LocalDate> today = () -> LocalDate.now(ZoneOffset.UTC);
	private final MeterRegistry meters;
	private final Map<String, Budget> budgets = new ConcurrentHashMap<>();
	private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();

	ModelGate(ModelProperties props, MeterRegistry meters) {
		this.perMinute = props.callsPerMinutePerGuild();
		this.meters = meters;
		daily.put(Quota.JEV, new Daily(props.dailyLimits().jev()));
		daily.put(Quota.CLOSE_CALLS, new Daily(props.dailyLimits().closeCalls()));
		daily.put(Quota.WRITER, new Daily(props.dailyLimits().writer()));
	}

	/** @return the answer, or empty when over budget, the breaker is open, the day's limit is used up, or the call failed */
	<T> Optional<T> call(long guildId, String feature, String provider, Quota quota, Supplier<T> call) {
		if (!budgets.computeIfAbsent(guildId + ":" + feature, k -> new Budget(perMinute)).take()) {
			count(feature, "BUDGET");
			return Optional.empty();
		}
		// The day's unit is taken before the breaker is asked: a half-open breaker hands out one probe, and a probe that then
		// wasn't made would never be recorded, leaving the breaker stuck. A unit the breaker refuses is given back.
		Daily day = daily.get(quota);
		if (!day.take(today.get(), quota)) {
			count(feature, "DAILY_LIMIT");
			return Optional.empty();
		}
		CircuitBreaker breaker = breaker(provider);
		if (!breaker.allow()) {
			day.giveBack();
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

	CircuitBreaker.State state(String provider) {
		return breaker(provider).state();
	}

	/** Breakers, budgets and daily counts live in memory; tests reset them. */
	void reset() {
		breakers.values().forEach(CircuitBreaker::reset);
		budgets.clear();
		daily.values().forEach(Daily::reset);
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

	/** Calls made today (UTC) for one job; a new day starts from zero. In memory, so a restart starts from zero too. */
	private static final class Daily {
		private final int limit;
		private LocalDate day;
		private int used;
		private LocalDate warned;

		Daily(int limit) {
			this.limit = limit;
		}

		synchronized boolean take(LocalDate today, Quota quota) {
			if (!today.equals(day)) {
				day = today;
				used = 0;
			}
			if (used >= limit) {
				if (!today.equals(warned)) {
					warned = today;
					log.warn("AI daily limit reached for {} ({} calls); rules alone until 00:00 UTC", quota, limit);
				}
				return false;
			}
			used++;
			return true;
		}

		/** A unit taken for a call that was then not made. */
		synchronized void giveBack() {
			used = Math.max(0, used - 1);
		}

		synchronized void reset() {
			day = null;
			used = 0;
			warned = null;
		}
	}
}
