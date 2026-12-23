package app.attention.understanding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * DEV-12 (R-LANG-19…28, P71): language coverage of the rule classifier. The romanised Hindi and Gujarati labels below were
 * written by the developer, not a native speaker; they still need a native reviewer (R-LANG-21).
 */
class LanguageCoverageTests {

	static SignalClassifier classifier() throws Exception {
		return new SignalClassifier(GoldenUnderstandingTests.newTopics());
	}

	/** A live incident: classified INCIDENT and urgent. */
	@ParameterizedTest
	@ValueSource(strings = { "Production API down chhe, checkout fail thai rahyu chhe.", "API abhi down hai, sabko 500 aa raha hai.",
			"API DOWN!!! SEV-1 🔴 500s", "ｐｒｏｄｕｃｔｉｏｎ ｉｓ ｄｏｗｎ", "prod databse dwn",
			"Production is down: java.lang.NullPointerException at Checkout.pay(Checkout.java:42)",
			"redis still down, checkout errors climbing", "redis still down, checkout API returning errors",
			"```\nALERT: production is down, 500 errors for everyone\n```" })
	void liveIncidents(String text) throws Exception {
		EventSignals s = classifier().classify(text, false);
		assertThat(s.eventType()).as(text + " → " + s).isEqualTo("INCIDENT");
		assertThat(s.urgency()).as(text + " → " + s).isGreaterThanOrEqualTo(0.8);
	}

	/** Not a live emergency: past, negated, quoted, in a code block, only a link, or chatter. */
	@ParameterizedTest
	@ValueSource(strings = { "kal outage hua tha, ab sab theek hai", "API down nathi, badhu barabar chhe",
			"```\nassert alert('production is down')\n```\nwrote a unit test for the alert text",
			"> Production Redis is down, checkout failing\nthat was last month, not current", "https://status.example.com/incidents/123",
			"the docs have a typo, plz fix teh wording", "" })
	void notLiveEmergencies(String text) throws Exception {
		EventSignals s = classifier().classify(text, false);
		assertThat(s.urgency()).as(text + " → " + s).isLessThan(0.65);
	}

	@Test
	void wholeWordsOnly_R_LANG_23() throws Exception {
		assertThat(classifier().classify("the rapidly growing capital plan", false).topics()).doesNotContain("api");
		assertThat(classifier().classify("the API is very slow today", false).topics()).contains("api");
	}

	@Test
	void anUnsupportedLanguageStaysLowConfidence_R_LANG_28() throws Exception {
		EventSignals s = classifier().classify("Ça marche pas, le serveur est en panne", false);
		assertThat(s.confidence()).as(s.toString()).isLessThanOrEqualTo(0.5);
		assertThat(s.urgency()).isLessThan(0.65);
	}
}
