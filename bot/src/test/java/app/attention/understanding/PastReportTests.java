package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** DEV-10 (R-LANG-08): a report about the past is not an active incident. */
class PastReportTests {

	@Test
	void aReportedPastOutageIsNotUrgent_R_LANG_08() throws Exception {
		EventSignals s = new SignalClassifier(GoldenUnderstandingTests.newTopics()).classify("The docs said an outage happened yesterday.", false);
		assertThat(s.urgency()).as(s.toString()).isLessThan(0.65);
	}
}
