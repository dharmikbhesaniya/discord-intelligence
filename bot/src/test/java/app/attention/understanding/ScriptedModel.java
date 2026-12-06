package app.attention.understanding;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/** A model whose behaviour tests control: answer, fail, or fail slowly. Counts calls. */
public class ScriptedModel implements DecisionModel {

	public enum Mode { ANSWER, FAIL, SLOW_FAIL }

	public volatile Mode mode = Mode.ANSWER;
	public volatile ModelSignals answer = new ModelSignals("INCIDENT", 1.0, 0.33, 0.9, "jev-1.14.0");
	public volatile String lastText;
	public final AtomicInteger calls = new AtomicInteger();

	@Override
	public String name() {
		return "scripted";
	}

	@Override
	public ModelSignals evaluate(ModelRequest request, Duration timeout) {
		calls.incrementAndGet();
		lastText = request.text();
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
				return answer;
			}
		}
	}

	public void reset() {
		mode = Mode.ANSWER;
		calls.set(0);
		lastText = null;
	}
}
