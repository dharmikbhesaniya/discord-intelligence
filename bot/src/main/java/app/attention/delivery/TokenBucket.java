package app.attention.delivery;

/** Simple token bucket refilled continuously. */
final class TokenBucket {
	private final double perSecond;
	private double tokens;
	private long lastNanos = System.nanoTime();

	TokenBucket(int perSecond) {
		this.perSecond = perSecond;
		this.tokens = perSecond;
	}

	synchronized void refill() {
		tokens = perSecond;
		lastNanos = System.nanoTime();
	}

	synchronized boolean tryTake() {
		long now = System.nanoTime();
		tokens = Math.min(perSecond, tokens + (now - lastNanos) / 1e9 * perSecond);
		lastNanos = now;
		if (tokens >= 1) {
			tokens -= 1;
			return true;
		}
		return false;
	}
}
