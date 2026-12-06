package app.attention.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import app.attention.discordadapter.UserError;
import org.junit.jupiter.api.Test;

class KeywordsTests {

	@Test
	void splitsTrimsLowercasesAndDeduplicates() {
		assertThat(Keywords.parse(" Redis, design   review\nREDIS,, \n sev1 ")).containsExactly("redis", "design review", "sev1");
	}

	@Test
	void emptyInputMeansNoKeywords() {
		assertThat(Keywords.parse(null)).isEmpty();
		assertThat(Keywords.parse("  \n ")).isEmpty();
	}

	@Test
	void lengthLimits_V_RULE_01() {
		assertThatThrownBy(() -> Keywords.parse("a, ok")).isInstanceOf(UserError.class).hasMessageContaining("a");
		assertThatThrownBy(() -> Keywords.parse("x".repeat(65))).isInstanceOf(UserError.class);
	}

	@Test
	void atMostOneHundred_V_RULE_01() {
		String hundredOne = IntStream.range(0, 101).mapToObj(i -> "kw" + i).collect(Collectors.joining(","));
		assertThatThrownBy(() -> Keywords.parse(hundredOne)).isInstanceOf(UserError.class).hasMessageContaining("100");
		String hundred = IntStream.range(0, 100).mapToObj(i -> "kw" + i).collect(Collectors.joining(","));
		assertThat(Keywords.parse(hundred)).hasSize(100);
	}
}
