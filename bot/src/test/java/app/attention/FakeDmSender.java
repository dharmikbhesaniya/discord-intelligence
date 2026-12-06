package app.attention;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import app.attention.delivery.DmSender;

/** Records DMs instead of sending them; tests can queue failures. */
public class FakeDmSender implements DmSender {

	public record Sent(long userId, DmMessage message, long atNanos) {
	}

	public final List<Sent> sent = new ArrayList<>();
	private final Deque<SendResult> scripted = new ArrayDeque<>();
	private long nextId = 1;
	/** Simulated Discord REST latency per DM (load tests). */
	public volatile long sendDelayMs = 0;

	public synchronized void willReturn(SendResult... results) {
		scripted.addAll(List.of(results));
	}

	public synchronized void reset() {
		sent.clear();
		scripted.clear();
	}

	@Override
	public SendResult send(long userId, DmMessage message) {
		if (sendDelayMs > 0) {
			try {
				Thread.sleep(sendDelayMs);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		return record(userId, message);
	}

	private synchronized SendResult record(long userId, DmMessage message) {
		SendResult r = scripted.isEmpty() ? new SendResult.Sent(nextId++) : scripted.poll();
		if (r instanceof SendResult.Sent) {
			sent.add(new Sent(userId, message, System.nanoTime()));
		}
		return r;
	}

	public synchronized List<Long> recipients() {
		return sent.stream().map(Sent::userId).toList();
	}
}
