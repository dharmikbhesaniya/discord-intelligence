package app.attention.text;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DEV-10: finds the key facts of a message — a deadline, a meeting time, a time that moved (old and new), a postponement or
 * cancellation, an explicit owner and an explicit action item — and keeps each exactly as written. Nothing is guessed: no
 * date, time or time zone is filled in; instead the facts say what a stated time leaves open.
 */
public final class FactExtractor {

	private static final String DAY = "(?:today|tonight|tomorrow|(?:this |next )?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday"
			+ "|tue|tues|wed|thu|thurs|fri)|next week|this week|next month|end of (?:the )?(?:day|week|month)|eod|eow|eom"
			+ "|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}(?:st|nd|rd|th)? (?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*"
			+ "|(?:jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]* \\d{1,2}(?:st|nd|rd|th)?)";
	private static final String CLOCK = "(?:\\d{1,2}(?::\\d{2})?\\s?(?:am|pm)|\\d{1,2}:\\d{2}|noon|midnight|at \\d{1,2}(?![\\d:]))";
	private static final String TZ = "(?-i:IST|UTC|GMT|PST|PDT|EST|EDT|CST|CDT|MST|MDT|CET|CEST|BST|JST|AEST|AEDT|SGT|HKT)";
	private static final String PART = "(?:\\b" + DAY + "\\b|\\b" + CLOCK + "\\b|\\b" + TZ + "\\b)";
	/** A time as written: day, clock and time-zone parts in any order, e.g. "Friday 5pm IST", "5pm IST tomorrow", "at 5". */
	private static final String PHRASE = PART + "(?:[ ,]+(?:on |at )?" + PART + ")*";

	private static final Pattern MOVE = Pattern.compile("(?i)\\b(?:moved|rescheduled|pushed(?: back)?|shifted|changed|delayed|bumped)\\b"
			+ "[^.;\\n]*?\\bfrom\\s+(" + PHRASE + ")\\s+to\\s+(" + PHRASE + ")");
	private static final Pattern POSTPONE = Pattern.compile("(?i)\\b(?:postponed|delayed|pushed(?: back)?)\\s+(?:to|until|till)\\s+(" + PHRASE + ")");
	private static final Pattern CANCEL = Pattern.compile("(?i)\\b(?:cancell?ed|called off|scrapped)\\b");
	private static final Pattern DEADLINE = Pattern.compile("(?i)\\b(?:deadline|due(?: date)?|closes|submit(?:ted)? by|by|before|until)\\b"
			+ "\\s*(?:is\\s+|:\\s*|on\\s+)?(" + PHRASE + ")");
	private static final Pattern MEETING = Pattern.compile("(?i)\\b(?:meeting|call|sync|standup|stand-up|demo|session|workshop|webinar"
			+ "|review|interview)\\b");
	private static final Pattern ANY_TIME = Pattern.compile("(?i)" + PHRASE);
	private static final Pattern OWNER = Pattern.compile("\\b([A-Z][\\w.-]{0,30})\\s+owns\\b|(?i:\\bowner\\s*:\\s*|\\bassigned to\\s+)([^\\s,;.]{1,32})");
	private static final Pattern ACTION = Pattern.compile("(?i)\\b(?:action item|todo|to-do|task)\\s*:\\s*([^;.\\n]{3,80})");
	private static final Pattern HAS_TZ = Pattern.compile("\\b" + TZ + "\\b");
	private static final Pattern HAS_DAY = Pattern.compile("(?i)\\b" + DAY + "\\b");
	private static final Pattern HAS_CLOCK = Pattern.compile("(?i)\\b" + CLOCK + "\\b");
	private static final Pattern AMPM_CLEAR = Pattern.compile("(?i)am|pm|:|noon|midnight");
	private static final Pattern OLD_INVALID = Pattern.compile("(?i)\\bno longer valid\\b|\\b(?:old|previous|earlier) [^.;\\n]{0,20}\\bdate\\b");

	private FactExtractor() {
	}

	public static MessageFacts extract(String text) {
		if (text == null || text.isBlank()) {
			return MessageFacts.NONE;
		}
		String deadline = null, when = null, from = null, to = null;
		boolean postponed = false;
		Matcher m = MOVE.matcher(text);
		if (m.find()) {
			from = m.group(1).strip();
			to = m.group(2).strip();
		}
		else if ((m = POSTPONE.matcher(text)).find()) {
			postponed = true;
			to = m.group(1).strip();
		}
		if ((m = DEADLINE.matcher(text)).find() && (from == null || text.toLowerCase().contains("deadline"))) {
			deadline = m.group(1).strip();
		}
		Matcher meeting = MEETING.matcher(text);
		if (deadline == null && from == null && to == null && meeting.find()) {
			Matcher after = ANY_TIME.matcher(text).region(meeting.end(), text.length());
			Matcher anywhere = ANY_TIME.matcher(text);
			when = after.find() ? after.group().strip() : anywhere.find() ? anywhere.group().strip() : null;
		}
		String owner = null;
		if ((m = OWNER.matcher(text)).find()) {
			owner = m.group(1) != null ? m.group(1) : m.group(2);
		}
		String action = (m = ACTION.matcher(text)).find() ? m.group(1).strip() : null;
		boolean cancelled = CANCEL.matcher(text).find();

		List<String> notes = new ArrayList<>();
		String times = String.join(" ", nonNull(deadline, when, from, to));
		if (HAS_CLOCK.matcher(times).find()) {
			if (!HAS_DAY.matcher(text).find()) {
				notes.add("day not stated");
			}
			Matcher clock = HAS_CLOCK.matcher(times);
			boolean unclear = false;
			while (clock.find()) {
				unclear |= !AMPM_CLEAR.matcher(clock.group()).find();
			}
			if (unclear) {
				notes.add("am/pm not stated");
			}
			if (!HAS_TZ.matcher(text).find()) {
				notes.add("time zone not stated");
			}
		}
		if ((postponed || from != null) && OLD_INVALID.matcher(text).find()) {
			notes.add("earlier date no longer valid");
		}
		return new MessageFacts(deadline, when, from, to, postponed, cancelled, owner, action, List.copyOf(notes));
	}

	private static List<String> nonNull(String... values) {
		List<String> out = new ArrayList<>();
		for (String v : values) {
			if (v != null) {
				out.add(v);
			}
		}
		return out;
	}
}
