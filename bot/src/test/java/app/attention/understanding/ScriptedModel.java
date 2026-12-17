package app.attention.understanding;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** A Jev stand-in whose behaviour tests control: answer, fail, or fail slowly. Records and counts every call. */
public class ScriptedModel implements DecisionModel {

	public enum Mode { ANSWER, FAIL, SLOW_FAIL }

	public volatile Mode mode = Mode.ANSWER;
	public volatile ModelSignals answer = new ModelSignals("INCIDENT", 1.0, 0.33, 0.9, "jev-1.14.0");
	/** Yes-probability per interest label (meaning match); unlisted labels answer 0. */
	public final Map<String, Double> interestYes = new ConcurrentHashMap<>();
	/** "Needs attention now" probability per close-call label; unlisted labels answer 0.5 (no change). */
	public final Map<String, Double> nowYes = new ConcurrentHashMap<>();
	/** Only close calls fail (understanding still answers). */
	public volatile boolean failCloseCalls;
	/** Runs when a close call is asked, before answering (tests check what was already committed). */
	public volatile Runnable onCloseCall = () -> {
	};
	public volatile String lastText;
	/** Every call, both kinds. */
	public final AtomicInteger calls = new AtomicInteger();
	public final List<UnderstandRequest> understandRequests = new CopyOnWriteArrayList<>();
	public final List<List<String>> closeCallRequests = new CopyOnWriteArrayList<>();

	@Override
	public String name() {
		return "scripted";
	}

	@Override
	public Understood understand(UnderstandRequest request, Duration timeout) {
		calls.incrementAndGet();
		understandRequests.add(request);
		lastText = request.text();
		behave();
		Optional<ModelSignals> signals = request.allowedEventTypes().isEmpty() ? Optional.empty() : Optional.of(answer);
		return new Understood(signals, request.interests().stream().map(i -> interestYes.getOrDefault(i.label(), 0.0)).toList());
	}

	@Override
	public List<Double> closeCalls(String text, List<String> labels, Duration timeout) {
		calls.incrementAndGet();
		closeCallRequests.add(List.copyOf(labels));
		lastText = text;
		onCloseCall.run();
		if (failCloseCalls) {
			throw new ModelUnavailable("scripted failure");
		}
		behave();
		return labels.stream().map(l -> nowYes.getOrDefault(l, 0.5)).toList();
	}

	private void behave() {
		switch (mode) {
			case FAIL -> throw new ModelUnavailable("scripted failure");
			case SLOW_FAIL -> {
				try {
					Thread.sleep(100);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				throw new ModelUnavailable("scripted timeout");
			}
			default -> {
			}
		}
	}

	public void reset() {
		mode = Mode.ANSWER;
		failCloseCalls = false;
		onCloseCall = () -> {
		};
		answer = new ModelSignals("INCIDENT", 1.0, 0.33, 0.9, "jev-1.14.0");
		calls.set(0);
		lastText = null;
		interestYes.clear();
		nowYes.clear();
		understandRequests.clear();
		closeCallRequests.clear();
	}
}
