package app.attention.text;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Same tokenization for message text and rule terms: lowercase, anything that isn't a letter or digit
 * splits words. So "On-call" matches "on call", and "redis" never matches inside "redistribute".
 */
public final class Tokens {

	private Tokens() {
	}

	public static List<String> of(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(t -> !t.isEmpty()).toList();
	}

	public static String key(String phrase) {
		return String.join(" ", of(phrase));
	}
}
