package app.attention.understanding;

import java.util.regex.Pattern;

/**
 * V-AI-02: what leaves the bot for an external model. Member/role/channel mentions become placeholders (no ids),
 * likely secrets and email addresses are removed, and text is capped at 1,000 characters.
 */
final class Redactor {

	static final int MAX_CHARS = 1000;
	private static final Pattern USER = Pattern.compile("<@!?\\d+>");
	private static final Pattern ROLE = Pattern.compile("<@&\\d+>");
	private static final Pattern CHANNEL = Pattern.compile("<#\\d+>");
	private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
	private static final Pattern SECRETS = Pattern.compile(
			"(?i)\\b(?:sk-[a-z0-9_-]{16,}|ghp_[a-z0-9]{20,}|xox[abpr]-[a-z0-9-]{10,}|AKIA[0-9A-Z]{16}|eyJ[\\w-]{10,}\\.[\\w-]{10,}\\.[\\w-]{10,}"
					+ "|[MN][\\w-]{23,25}\\.[\\w-]{6}\\.[\\w-]{27,}|[a-f0-9]{32,}|(?:password|passwd|secret|token|api[_-]?key)\\s*[:=]\\s*\\S+)");

	private Redactor() {
	}

	static String redact(String text) {
		if (text == null) {
			return "";
		}
		String s = USER.matcher(text).replaceAll("@member");
		s = ROLE.matcher(s).replaceAll("@role");
		s = CHANNEL.matcher(s).replaceAll("#channel");
		s = SECRETS.matcher(s).replaceAll("[redacted]");
		s = EMAIL.matcher(s).replaceAll("[email]");
		return s.length() <= MAX_CHARS ? s : s.substring(0, MAX_CHARS);
	}

	/** Members' own short words (labels, hints): redacted, on one line, at most {@code max} characters. */
	static String clip(String s, int max) {
		String one = redact(s).replaceAll("\\s+", " ").strip();
		return one.length() <= max ? one : one.substring(0, max);
	}
}
