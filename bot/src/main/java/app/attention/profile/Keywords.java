package app.attention.profile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.attention.discordadapter.UserError;

/** Parses member-entered keyword lists (V-RULE-01, V-INT-05). */
public final class Keywords {

	public static final int MAX = 100;
	public static final int MIN_LENGTH = 2;
	public static final int MAX_LENGTH = 64;

	private Keywords() {
	}

	/** Splits on commas and new lines, trims, lowercases and de-duplicates (order kept). */
	public static List<String> parse(String raw) {
		if (raw == null || raw.isBlank()) {
			return List.of();
		}
		Set<String> out = new LinkedHashSet<>();
		List<String> bad = new ArrayList<>();
		for (String part : raw.split("[,\\n]")) {
			String k = part.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
			if (k.isEmpty()) {
				continue;
			}
			if (k.length() < MIN_LENGTH || k.length() > MAX_LENGTH) {
				bad.add(k);
			}
			else {
				out.add(k);
			}
		}
		if (!bad.isEmpty()) {
			throw new UserError("Keywords must be " + MIN_LENGTH + "–" + MAX_LENGTH + " characters. Fix: " + String.join(", ", bad));
		}
		if (out.size() > MAX) {
			throw new UserError("You can watch at most " + MAX + " keywords (you entered " + out.size() + ").");
		}
		return List.copyOf(out);
	}
}
