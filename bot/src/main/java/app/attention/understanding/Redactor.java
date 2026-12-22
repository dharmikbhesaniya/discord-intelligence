package app.attention.understanding;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V-AI-02, DEV-06: what leaves the bot for an external model. Treat the text as untrusted and remove, conservatively:
 * private-key blocks; links down to their host (no user, password, path or query, which is where tokens live); member,
 * role and channel mentions and plain typed handles (no ids or names; @everyone and @here stay); likely secrets and
 * tokens; email addresses; phone-like numbers. Text is capped at 1,000 characters.
 */
final class Redactor {

	static final int MAX_CHARS = 1000;
	private static final Pattern PEM = Pattern.compile("-----BEGIN [A-Z ]+-----[\\s\\S]*?(?:-----END [A-Z ]+-----|$)");
	private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?|ftp)://(?:[^\\s/?#@]*@)?([^\\s/?#:]+)\\S*");
	private static final Pattern USER = Pattern.compile("<@!?\\d+>");
	private static final Pattern ROLE = Pattern.compile("<@&\\d+>");
	private static final Pattern CHANNEL = Pattern.compile("<#\\d+>");
	private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+[\\w.~+/=-]{8,}");
	private static final Pattern SECRETS = Pattern.compile(
			"(?i)\\b(?:sk-[a-z0-9_-]{16,}|(?:sk|pk|rk)_(?:live_|test_)?[a-z0-9]{16,}|ghp_[a-z0-9]{20,}|github_pat_[a-z0-9_]{20,}"
					+ "|xox[abpr]-[a-z0-9-]{10,}|AKIA[0-9A-Z]{16}|AIza[0-9a-z_-]{30,}|eyJ[\\w-]{10,}\\.[\\w-]{10,}\\.[\\w-]{10,}"
					+ "|[MN][\\w-]{23,25}\\.[\\w-]{6}\\.[\\w-]{27,}|[a-f0-9]{32,})"
					+ "|(?i)[a-z_-]*(?:password|passwd|pwd|secret|token|api[_-]?key|apikey)\\s*[:=]\\s*\\S+");
	private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
	/** Phone shapes only, so dates, times, codes and versions stay: +international, 3-3-4 local, or 10+ digits in a row. */
	private static final Pattern PHONE = Pattern.compile(
			"(?<![\\w+])(?:\\+\\d[\\d\\s().-]{7,}\\d|\\(?\\d{3}\\)?[\\s.-]\\d{3}[\\s.-]\\d{4}|\\d{10,})(?!\\w)");
	private static final Pattern HANDLE = Pattern.compile("(?<![\\w@.])@(?!(?:everyone|here|member|role)\\b)[A-Za-z0-9_.]{2,32}");

	private Redactor() {
	}

	static String redact(String text) {
		if (text == null) {
			return "";
		}
		String s = PEM.matcher(text).replaceAll("[redacted]");
		s = URL.matcher(s).replaceAll(m -> Matcher.quoteReplacement("[link: " + m.group(1).toLowerCase() + "]"));
		s = USER.matcher(s).replaceAll("@member");
		s = ROLE.matcher(s).replaceAll("@role");
		s = CHANNEL.matcher(s).replaceAll("#channel");
		s = BEARER.matcher(s).replaceAll("[redacted]");
		s = SECRETS.matcher(s).replaceAll("[redacted]");
		s = EMAIL.matcher(s).replaceAll("[email]");
		s = PHONE.matcher(s).replaceAll("[number]");
		s = HANDLE.matcher(s).replaceAll("@member");
		return s.length() <= MAX_CHARS ? s : s.substring(0, MAX_CHARS);
	}

	/** Members' own short words (labels, hints): redacted, on one line, at most {@code max} characters. */
	static String clip(String s, int max) {
		String one = redact(s).replaceAll("\\s+", " ").strip();
		return one.length() <= max ? one : one.substring(0, max);
	}
}
