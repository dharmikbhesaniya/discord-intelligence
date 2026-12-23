package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

/** DEV-17: each AI service is checked privately and reported as working, key rejected or unreachable; never the key. */
class AiHealthTests {

	static DecisionModel jev(ProviderHealth h) {
		return new DecisionModel() {
			@Override
			public String name() {
				return "jev-1.16.0";
			}

			@Override
			public Understood understand(UnderstandRequest r, Duration t) {
				return new Understood(java.util.Optional.empty(), List.of());
			}

			@Override
			public List<Double> closeCalls(String text, List<String> labels, Duration t) {
				return List.of();
			}

			@Override
			public ProviderHealth check(Duration timeout) {
				return h;
			}
		};
	}

	static WriterGateway writer(ProviderHealth h) {
		return new WriterGateway() {
			@Override
			public String provider() {
				return "openai";
			}

			@Override
			public String model() {
				return "gpt-6-luna";
			}

			@Override
			public String ask(Ask ask, Duration timeout) {
				return "{}";
			}

			@Override
			public ProviderHealth check(Duration timeout) {
				return h;
			}
		};
	}

	@Test
	void aRejectedJevKeyMeansRulesOnlyWhileAWorkingWriterStaysOn_DEV17() {
		AiHealth h = new AiHealth(jev(ProviderHealth.rejected("HTTP 401")), writer(ProviderHealth.working()));
		h.checkNow();
		assertThat(h.jevUsable()).isFalse();
		assertThat(h.writerUsable()).isTrue();
		assertThat(h.summary()).contains("Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone")
				.contains("ChatGPT (gpt-6-luna): working");
	}

	@Test
	void unreachableIsReportedButNotTreatedAsRejected_DEV17() {
		AiHealth h = new AiHealth(jev(ProviderHealth.unreachable("timeout")), null);
		h.checkNow();
		assertThat(h.jevUsable()).as("a network hiccup isn't a bad key: keep trying (the breaker handles outages)").isTrue();
		assertThat(h.summary()).contains("Jev (jev-1.16.0): unreachable (timeout)").contains("writer: not configured");
	}

	@Test
	void nothingConfigured_DEV17() {
		AiHealth h = new AiHealth((DecisionModel) null, (WriterGateway) null);
		h.checkNow();
		assertThat(h.summary()).isEqualTo("AI: not configured — the rules decide alone");
		assertThat(List.of(h.jevUsable(), h.writerUsable())).containsOnly(true);
	}
}
