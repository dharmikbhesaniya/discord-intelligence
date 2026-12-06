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
		return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(t -> !t.isEmpty()).map(Tokens::singular).toList();
	}

	/**
	 * Light plural folding, applied identically to messages and rule terms: "deploys" matches "deploy", "queries" matches
	 * "query". Only plural endings; verb forms ("failing", "deployed") are listed explicitly in the lexicons.
	 */
	static String singular(String t) {
		if (t.length() > 4 && t.endsWith("ies")) {
			return t.substring(0, t.length() - 3) + "y";
		}
		if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss") && !t.endsWith("us") && !t.endsWith("is")) {
			return t.substring(0, t.length() - 1);
		}
		return t;
	}

	public static String key(String phrase) {
		return String.join(" ", of(phrase));
	}
}
