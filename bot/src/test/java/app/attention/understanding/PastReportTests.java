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

	/** DEV-11 (R-LANG-16): a training event about security is not an active security alert; a real warning still is. */
	@Test
	void aSecurityWorkshopIsNotAnAlert_R_LANG_16() throws Exception {
		var c = new SignalClassifier(GoldenUnderstandingTests.newTopics());
		EventSignals workshop = c.classify("Security team workshop on phishing education.", false);
		assertThat(workshop.eventType()).as(workshop.toString()).isNotEqualTo("SECURITY_ALERT");
		assertThat(workshop.urgency()).as(workshop.toString()).isLessThan(0.65);
		EventSignals warning = c.classify("Watch out for a phishing DM pretending to be a moderator asking for your 2FA codes", false);
		assertThat(warning.eventType()).isEqualTo("SECURITY_ALERT");
	}
}
