package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

class ModelSafetyTests {

	@Test
	void redactionRemovesIdentitiesAndSecrets_V_AI_02() {
		String out = Redactor.redact("<@123456789012345678> ask <@&9876543210> in <#555>: token=abc123 and mail jane.doe@example.com, key sk-abcdefghijklmnopqrstuv");
		assertThat(out).contains("@member", "@role", "#channel", "[redacted]", "[email]")
				.doesNotContain("123456789012345678", "9876543210", "555", "abc123", "jane.doe", "sk-abcdefghij");
		assertThat(Redactor.redact("x".repeat(5000))).hasSize(Redactor.MAX_CHARS);
		assertThat(Redactor.redact(null)).isEmpty();
	}

	static class TestClock extends Clock {
		Instant now = Instant.parse("2026-12-07T08:00:00Z");
		@Override public ZoneId getZone() { return ZoneOffset.UTC; }
		@Override public Clock withZone(ZoneId zone) { return this; }
		@Override public Instant instant() { return now; }
	}

	@Test
	void breakerOpensOnFailuresAndProbesAfterTheWait_F14() {
		TestClock clock = new TestClock();
		CircuitBreaker b = new CircuitBreaker(20, 10, 0.5, Duration.ofSeconds(30), clock);
		for (int i = 0; i < 9; i++) {
			assertThat(b.allow()).isTrue();
			b.record(false);
		}
		assertThat(b.state()).as("needs at least 10 calls").isEqualTo(CircuitBreaker.State.CLOSED);
		b.record(false);
		assertThat(b.state()).isEqualTo(CircuitBreaker.State.OPEN);
		assertThat(b.allow()).isFalse();

		clock.now = clock.now.plusSeconds(31);
		assertThat(b.allow()).as("one probe").isTrue();
		assertThat(b.allow()).as("only one probe at a time").isFalse();
		b.record(false);
		assertThat(b.state()).isEqualTo(CircuitBreaker.State.OPEN);

		clock.now = clock.now.plusSeconds(31);
		assertThat(b.allow()).isTrue();
		b.record(true);
		assertThat(b.state()).isEqualTo(CircuitBreaker.State.CLOSED);
	}

	@Test
	void mostlySuccessfulCallsKeepTheBreakerClosed() {
		CircuitBreaker b = new CircuitBreaker(20, 10, 0.5, Duration.ofSeconds(30), new TestClock());
		for (int i = 0; i < 40; i++) {
			b.record(i % 3 != 0);
		}
		assertThat(b.state()).isEqualTo(CircuitBreaker.State.CLOSED);
	}

	@Test
	void severeRuleVerdictIsKeptWhenTheModelDisagrees_V_AI_06() {
		EventSignals rules = new EventSignals("INCIDENT", List.of("redis"), 0.7, 0.05, 0.9, 0.85, "rules");
		EventSignals combined = Understanding.combine(rules, new DecisionModel.ModelSignals("SOCIAL", 0.1, 0.0, 0.9, "jev-1.14.0"));
		assertThat(combined.eventType()).isEqualTo("INCIDENT");
		assertThat(combined.confidence()).isEqualTo(0.75, org.assertj.core.data.Offset.offset(1e-9));
		assertThat(combined.source()).isEqualTo("model:jev-1.14.0");
	}

	@Test
	void unsureRulesDeferToTheModel() {
		EventSignals rules = new EventSignals("INCIDENT", List.of(), 0.1, 0.05, 0.9, 0.65, "rules");   // "Prod is on fire lol jk"
		EventSignals combined = Understanding.combine(rules, new DecisionModel.ModelSignals("SOCIAL", 0.05, 0.0, 0.92, "jev-1.14.0"));
		assertThat(combined.eventType()).isEqualTo("SOCIAL");
		assertThat(combined.significance()).isEqualTo(0.1);
		assertThat(combined.confidence()).isEqualTo(0.92);
	}
}
