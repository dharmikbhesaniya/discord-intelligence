package app.attention.understanding;

import org.junit.jupiter.api.Test;

/** Development-set measurement: the set the lexicons are tuned on. Prints every miss. */
class DevSetTests {

	@Test
	void measureDevelopmentSet() throws Exception {
		ClassifierScore s = ClassifierScore.of(new SignalClassifier(ModelIntegrationTests.topics()), "contracts/dev/understanding-dev.json");
		System.out.println("DEV " + s.summary("development set"));
		s.misses().forEach(m -> System.out.println("  DEVMISS " + m));
		// Regression floors (measured 2026-12-06 after tuning; urgency labels are partly inconsistent, see the report).
		org.assertj.core.api.Assertions.assertThat(s.type()).isGreaterThanOrEqualTo(106);
		org.assertj.core.api.Assertions.assertThat(s.topics()).isGreaterThanOrEqualTo(106);
		org.assertj.core.api.Assertions.assertThat(s.urgency()).isGreaterThanOrEqualTo(87);   // 85 before the 2026-12-16 context rules
		org.assertj.core.api.Assertions.assertThat(s.action()).isGreaterThanOrEqualTo(101);
	}
}
