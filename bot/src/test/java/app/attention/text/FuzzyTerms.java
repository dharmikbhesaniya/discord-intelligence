package app.attention.text;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DEV-30 (benchmark only, not used by the bot): a small local "close enough" matcher for topic words — no model, no network,
 * nothing stored. It was measured against the rules and NOT adopted: it adds false matches (see SemanticBenchmarkTests). It finds a topic's own
 * word written differently: another form ("deploying", "evicted"), a small typo ("kubernets", "postgress"), or split or
 * joined ("back-end", "meet-up", "u.i."). It never finds synonyms. Exact matches are left to the rules (they already match).
 */
public final class FuzzyTerms {

	/** Single-word terms shorter than this are only matched exactly (and as joined pieces): "ci", "db", "pod" are too short. */
	static final int MIN_FUZZY_LENGTH = 5;

	private FuzzyTerms() {
	}

	/** Topics whose words appear in the text in a near form, but not exactly. */
	public static Set<String> topics(String text, Map<String, ? extends Collection<String>> termsByTopic) {
		List<String> tokens = Tokens.of(text);
		Set<String> exact = new java.util.HashSet<>(tokens);
		List<String> joined = new ArrayList<>();
		for (int i = 0; i + 1 < tokens.size(); i++) {
			joined.add(tokens.get(i) + tokens.get(i + 1));
		}
		for (int i = 0; i + 2 < tokens.size(); i++) {
			joined.add(tokens.get(i) + tokens.get(i + 1) + tokens.get(i + 2));
		}
		Set<String> out = new LinkedHashSet<>();
		for (var e : termsByTopic.entrySet()) {
			for (String raw : e.getValue()) {
				String term = Tokens.key(raw);
				if (term.contains(" ") || term.isEmpty()) {
					continue;                                                  // multi-word terms: exact only (the rules)
				}
				if (exact.contains(term)) {
					continue;                                                  // the rules already match it
				}
				if (joined.contains(term) || tokens.stream().anyMatch(t -> near(t, term))) {
					out.add(e.getKey());
					break;
				}
			}
		}
		return out;
	}

	/** Another form of the same word, or a typo of at most 1 (or 2, for words of 8+ letters) edits. */
	static boolean near(String token, String term) {
		if (term.length() < MIN_FUZZY_LENGTH || token.length() < MIN_FUZZY_LENGTH - 1 || !Character.isLetter(token.charAt(0))) {
			return false;
		}
		int common = commonPrefix(token, term);
		int shorter = Math.min(token.length(), term.length());
		if (common >= Math.max(5, shorter - 2) && Math.abs(token.length() - term.length()) <= 4) {
			return true;                                                       // deploying ~ deploy, evicted ~ eviction, alerting ~ alert
		}
		int allowed = term.length() >= 8 ? 2 : 1;
		return Math.abs(token.length() - term.length()) <= allowed && edits(token, term, allowed) <= allowed;
	}

	private static int commonPrefix(String a, String b) {
		int n = Math.min(a.length(), b.length()), i = 0;
		while (i < n && a.charAt(i) == b.charAt(i)) {
			i++;
		}
		return i;
	}

	/** Damerau–Levenshtein distance, stopping early once it exceeds {@code max}. */
	static int edits(String a, String b, int max) {
		int[][] d = new int[a.length() + 1][b.length() + 1];
		for (int i = 0; i <= a.length(); i++) d[i][0] = i;
		for (int j = 0; j <= b.length(); j++) d[0][j] = j;
		for (int i = 1; i <= a.length(); i++) {
			int rowMin = Integer.MAX_VALUE;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
				if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
					d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
				}
				rowMin = Math.min(rowMin, d[i][j]);
			}
			if (rowMin > max) {
				return max + 1;
			}
		}
		return d[a.length()][b.length()];
	}
}
