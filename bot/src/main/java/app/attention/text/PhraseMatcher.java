package app.attention.text;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Whole-word phrase lookup: every phrase is stored by its token sequence, and a message is scanned once by
 * looking up its 1..N-word windows. Cost grows with message length, not with the number of rules.
 */
public final class PhraseMatcher<T> {

	private final Map<String, Set<T>> byPhrase = new HashMap<>();
	private int maxWords = 1;

	public void add(String phrase, T target) {
		String key = Tokens.key(phrase);
		if (key.isEmpty()) {
			return;
		}
		byPhrase.computeIfAbsent(key, k -> new HashSet<>()).add(target);
		maxWords = Math.max(maxWords, key.split(" ").length);
	}

	public Set<T> scan(List<String> tokens) {
		Set<T> hits = new HashSet<>();
		for (int i = 0; i < tokens.size(); i++) {
			StringBuilder window = new StringBuilder();
			for (int n = 0; n < maxWords && i + n < tokens.size(); n++) {
				if (n > 0) {
					window.append(' ');
				}
				window.append(tokens.get(i + n));
				Set<T> found = byPhrase.get(window.toString());
				if (found != null) {
					hits.addAll(found);
				}
			}
		}
		return hits;
	}

	public int size() {
		return byPhrase.size();
	}
}
