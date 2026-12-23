package app.attention.text;

/**
 * Member text shown in a bot message must never ping anyone or pose as a link. One place for the replacements used by DMs,
 * digests, inbox lines, reminders, facts and AI summaries.
 */
public final class SafeText {

	/** A zero-width space after "@", so "@everyone" or "@name" can't ping. */
	static final String NO_PING = "@\u200b";

	private SafeText() {
	}

	/** "@" can't ping. */
	public static String noPings(String s) {
		return s == null ? null : s.replace("@", NO_PING);
	}

	/** Square brackets become round ones, so "[text](url)" can't become a link. */
	public static String noLinks(String s) {
		return s == null ? null : s.replace("[", "(").replace("]", ")");
	}

	/** Both: the usual treatment for member text shown inline. */
	public static String inline(String s) {
		return noPings(noLinks(s));
	}

	/** Discord quote: "> " before every line. */
	public static String quote(String s) {
		return "> " + (s == null ? "" : s.replace("\n", "\n> "));
	}
}
