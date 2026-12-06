package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContentNormalizerTests {

	@Test
	void removesInvisibleAndControlCharacters_V_ING_09() {
		assertThat(ContentNormalizer.normalize("re​d‍is\u0000 is\u0007 down﻿")).isEqualTo("redis is down");
	}

	@Test
	void keepsLineBreaksAndTabs() {
		assertThat(ContentNormalizer.normalize("a\nb\tc")).isEqualTo("a\nb\tc");
	}

	@Test
	void appliesNfkcSoLookalikesMatch() {
		assertThat(ContentNormalizer.normalize("ｓｅｖ１")).isEqualTo("sev1");
	}

	@Test
	void truncatesToFourThousandWithoutSplittingAnEmoji() {
		String text = "x".repeat(3999) + "😀" + "tail";
		String out = ContentNormalizer.normalize(text);
		assertThat(out.length()).isLessThanOrEqualTo(4000);
		assertThat(Character.isHighSurrogate(out.charAt(out.length() - 1))).isFalse();
	}

	@Test
	void nullBecomesEmpty() {
		assertThat(ContentNormalizer.normalize(null)).isEmpty();
	}
}
