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

	public synchronized void willReturn(SendResult... results) {
		scripted.addAll(List.of(results));
	}

	public synchronized void reset() {
		sent.clear();
		scripted.clear();
	}

	@Override
	public synchronized SendResult send(long userId, DmMessage message) {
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
