package app.attention.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhraseMatcherTests {

	final PhraseMatcher<String> m = new PhraseMatcher<>();

	PhraseMatcherTests() {
		m.add("redis", "redis");
		m.add("on-call", "oncall");
		m.add("design review", "review");
		m.add("CVE-", "cve");
	}

	@Test
	void matchesWholeWordsCaseInsensitively() {
		assertThat(m.scan(Tokens.of("REDIS is down"))).containsExactly("redis");
		assertThat(m.scan(Tokens.of("we redistribute load"))).as("no partial-word matches").isEmpty();
	}

	@Test
	void matchesPhrasesAcrossPunctuation() {
		assertThat(m.scan(Tokens.of("Who is on call tonight?"))).containsExactly("oncall");
		assertThat(m.scan(Tokens.of("the design-review is moved"))).containsExactly("review");
		assertThat(m.scan(Tokens.of("CVE-2026-1187 affects us"))).containsExactly("cve");
	}

	@Test
	void findsSeveralHitsInOneMessage() {
		assertThat(m.scan(Tokens.of("redis alert: on-call please join the design review"))).containsExactlyInAnyOrder("redis", "oncall", "review");
	}

	@Test
	void emptyTextHasNoHits() {
		assertThat(m.scan(Tokens.of(""))).isEmpty();
		assertThat(m.scan(Tokens.of(null))).isEmpty();
	}
}
