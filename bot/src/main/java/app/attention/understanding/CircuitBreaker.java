package app.attention.understanding;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * F14: after too many failures the model is skipped (rules only) for a while, then one probe call decides
 * whether to close again. Opens when ≥ 50% of the last 20 calls failed (with at least 10 calls).
 */
final class CircuitBreaker {

	enum State { CLOSED, OPEN, HALF_OPEN }

	private final int window;
	private final int minCalls;
	private final double failureRate;
	private final Duration openFor;
	private final Clock clock;
	private final Deque<Boolean> results = new ArrayDeque<>();
	private State state = State.CLOSED;
	private Instant openedAt;
	private boolean probing;

	CircuitBreaker(int window, int minCalls, double failureRate, Duration openFor, Clock clock) {
		this.window = window;
		this.minCalls = minCalls;
		this.failureRate = failureRate;
		this.openFor = openFor;
		this.clock = clock;
	}

	static CircuitBreaker standard() {
		return new CircuitBreaker(20, 10, 0.5, Duration.ofSeconds(30), Clock.systemUTC());
	}

	/** May a call be made now? In HALF_OPEN only one probe at a time. */
	synchronized boolean allow() {
		if (state == State.OPEN && clock.instant().isAfter(openedAt.plus(openFor))) {
			state = State.HALF_OPEN;
			probing = false;
		}
		if (state == State.HALF_OPEN) {
			if (probing) {
				return false;
			}
			probing = true;
			return true;
		}
		return state == State.CLOSED;
	}

	synchronized void record(boolean success) {
		if (state == State.HALF_OPEN) {
			probing = false;
			if (success) {
				state = State.CLOSED;
				results.clear();
			}
			else {
				open();
			}
			return;
		}
		results.addLast(success);
		while (results.size() > window) {
			results.removeFirst();
		}
		long failures = results.stream().filter(ok -> !ok).count();
		if (results.size() >= minCalls && failures >= failureRate * results.size()) {
			open();
		}
	}

	synchronized void reset() {
		state = State.CLOSED;
		results.clear();
		probing = false;
	}

	synchronized State state() {
		return state;
	}

	private void open() {
		state = State.OPEN;
		openedAt = clock.instant();
		results.clear();
	}
}
