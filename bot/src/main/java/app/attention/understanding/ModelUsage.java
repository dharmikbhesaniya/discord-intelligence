package app.attention.understanding;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** P69: tokens each AI provider used, from each response's own usage numbers, so spend is visible in Grafana. */
@Component
class ModelUsage {

	private final MeterRegistry meters;

	ModelUsage(MeterRegistry meters) {
		this.meters = meters;
	}

	void record(String provider, long inputTokens, long outputTokens) {
		if (inputTokens > 0) {
			meters.counter("attention.model.tokens", "provider", provider, "direction", "input").increment(inputTokens);
		}
		if (outputTokens > 0) {
			meters.counter("attention.model.tokens", "provider", provider, "direction", "output").increment(outputTokens);
		}
	}
}
