package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

/** P69: daily ceilings on AI calls, one per job, so spend can't grow with traffic. */
class ModelGateTests {

	final SimpleMeterRegistry meters = new SimpleMeterRegistry();

	ModelGate gate(int jev, int closeCalls, int writer) {
		var props = new ModelProperties("auto", "auto", Duration.ofSeconds(3), 0.7, 1000, 0.05,
				new ModelProperties.DailyLimits(jev, closeCalls, writer), new ModelProperties.Jev("u", "jev-1.16.0", ""),
				new ModelProperties.Claude("claude-haiku-5-5", "", "u", Duration.ofSeconds(10)), new ModelProperties.OpenAi("gpt-6-luna", "", "u", "none"),
				new ModelProperties.Features(true, true, true, true), new ModelProperties.Governance(Duration.ofSeconds(6), 1.0, 4));
		return new ModelGate(props, meters);
	}

	ModelGate gate(int writer, double serverShare, int maxConcurrent) {
		var props = new ModelProperties("auto", "auto", Duration.ofSeconds(3), 0.7, 1000, 0.05,
				new ModelProperties.DailyLimits(100, 100, writer), new ModelProperties.Jev("u", "jev-1.16.0", ""),
				new ModelProperties.Claude("claude-haiku-5-5", "", "u", Duration.ofSeconds(10)), new ModelProperties.OpenAi("gpt-6-luna", "", "u", "none"),
				new ModelProperties.Features(true, true, true, true), new ModelProperties.Governance(Duration.ofSeconds(6), serverShare, maxConcurrent));
		return new ModelGate(props, meters);
	}

	/** DEV-18 (R-AI-20): one busy server can use at most its share of a daily ceiling; others still get theirs. */
	@Test
	void oneServerCanUseAtMostItsShareOfADailyLimit_DEV18() {
		ModelGate gate = gate(4, 0.5, 4);
		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "a")).isPresent();
		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "b")).isPresent();
		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "c")).as("server 1 used its half").isEmpty();
		assertThat(meters.counter("attention.model.calls", "feature", "summary", "result", "SERVER_DAILY_LIMIT").count()).isEqualTo(1);
		assertThat(gate.call(2, "summary", "claude", ModelGate.Quota.WRITER, () -> "d")).as("server 2 isn't starved").isPresent();
		assertThat(gate.call(2, "summary", "claude", ModelGate.Quota.WRITER, () -> "e")).isPresent();
		assertThat(gate.call(3, "summary", "claude", ModelGate.Quota.WRITER, () -> "f")).as("the shared ceiling is used up").isEmpty();
		assertThat(meters.counter("attention.model.calls", "feature", "summary", "result", "DAILY_LIMIT").count()).isEqualTo(1);
	}

	/** DEV-18: beyond the concurrency limit a call is skipped (the rules decide), not queued, and costs no daily unit. */
	@Test
	void callsBeyondTheConcurrencyLimitAreSkippedNotQueued_DEV18() throws Exception {
		ModelGate gate = gate(2, 1.0, 1);
		java.util.concurrent.CountDownLatch inCall = new java.util.concurrent.CountDownLatch(1), release = new java.util.concurrent.CountDownLatch(1);
		var first = java.util.concurrent.CompletableFuture.supplyAsync(() -> gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> {
			inCall.countDown();
			try {
				release.await(5, java.util.concurrent.TimeUnit.SECONDS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return "slow";
		}));
		assertThat(inCall.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "second")).as("busy: skipped").isEmpty();
		assertThat(meters.counter("attention.model.calls", "feature", "summary", "result", "BUSY").count()).isEqualTo(1);
		release.countDown();
		assertThat(first.get(5, java.util.concurrent.TimeUnit.SECONDS)).contains("slow");
		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, () -> "third")).as("the skipped call cost no daily unit").contains("third");
	}

	@Test
	void dailyLimitStopsOnlyThatJobUntilTheNextUtcDay() {
		ModelGate gate = gate(5, 5, 2);
		AtomicReference<LocalDate> day = new AtomicReference<>(LocalDate.of(2026, 12, 17));
		gate.today = day::get;
		AtomicInteger asked = new AtomicInteger();

		assertThat(gate.call(1, "summary", "claude", ModelGate.Quota.WRITER, asked::incrementAndGet)).isPresent();
		assertThat(gate.call(2, "summary", "claude", ModelGate.Quota.WRITER, asked::incrementAndGet)).as("across servers").isPresent();
		assertThat(gate.call(3, "summary", "claude", ModelGate.Quota.WRITER, asked::incrementAndGet)).isEmpty();
		assertThat(asked).as("the model isn't called over the limit").hasValue(2);
		assertThat(meters.counter("attention.model.calls", "feature", "summary", "result", "DAILY_LIMIT").count()).isEqualTo(1);

		assertThat(gate.call(1, "understand", "jev", ModelGate.Quota.JEV, () -> "jev")).as("other jobs keep their own limit").isPresent();

		day.set(LocalDate.of(2026, 12, 18));
		assertThat(gate.call(3, "summary", "claude", ModelGate.Quota.WRITER, asked::incrementAndGet)).as("a new day").isPresent();
	}

	@Test
	void aFailedCallStillCountsAgainstTheDailyLimit() {
		ModelGate gate = gate(1, 5, 5);
		assertThat(gate.call(1, "understand", "jev", ModelGate.Quota.JEV, () -> {
			throw new DecisionModel.ModelUnavailable("HTTP 500");
		})).isEmpty();
		assertThat(gate.call(1, "understand", "jev", ModelGate.Quota.JEV, () -> "x")).as("the provider may still bill a failed call").isEmpty();
	}

	@Test
	void tokensAreCountedPerProviderAndDirection() {
		ModelUsage usage = new ModelUsage(meters);
		usage.record("jev", 428, 0);
		usage.record("jev", 100, 0);
		usage.record("openai", 300, 40);
		assertThat(meters.counter("attention.model.tokens", "provider", "jev", "direction", "input").count()).isEqualTo(528);
		assertThat(meters.counter("attention.model.tokens", "provider", "openai", "direction", "output").count()).isEqualTo(40);
	}

	/** A clock tests move by hand. */
	static final class MutableClock extends Clock {
		Instant now = Instant.parse("2026-12-17T10:00:00Z");

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@Test
	void aUsedUpDailyLimitNeverLeavesTheBreakerStuck() {
		ModelGate gate = gate(100, 1, 300);
		MutableClock clock = new MutableClock();
		gate.clock = clock;
		assertThat(gate.call(1, "close_call", "jev", ModelGate.Quota.CLOSE_CALLS, () -> "ok")).as("the day's only close call").isPresent();
		for (int i = 0; i < 10; i++) {
			gate.call(1, "understand", "jev", ModelGate.Quota.JEV, () -> {
				throw new DecisionModel.ModelUnavailable("blip");
			});
		}
		assertThat(gate.state("jev")).isEqualTo(CircuitBreaker.State.OPEN);
		clock.now = clock.now.plusSeconds(31);
		assertThat(gate.call(1, "close_call", "jev", ModelGate.Quota.CLOSE_CALLS, () -> "x")).as("over the daily limit").isEmpty();
		assertThat(gate.call(1, "understand", "jev", ModelGate.Quota.JEV, () -> "probe")).as("the probe is still free for Jev").contains("probe");
		assertThat(gate.state("jev")).isEqualTo(CircuitBreaker.State.CLOSED);
	}

	@Test
	void unexpectedErrorsCountAsFailuresAndNeverEscape() {
		ModelGate gate = gate(100, 100, 100);
		assertThat(gate.call(1, "summary", "openai", ModelGate.Quota.WRITER, () -> {
			throw new IllegalArgumentException("unsupported URI api.openai.com/v1/chat/completions");
		})).isEmpty();
		assertThat(meters.counter("attention.model.calls", "feature", "summary", "result", "FAILED").count()).isEqualTo(1);
	}
}
