package app.attention.text;

import java.util.ArrayList;
import java.util.List;

/**
 * DEV-10: key facts of a message, each exactly as written (never a guessed date, time or time zone). Null or false when the
 * message doesn't state it. {@code notes} say what a stated time leaves open ("time zone not stated").
 */
public record MessageFacts(String deadline, String when, String movedFrom, String movedTo, boolean postponed, boolean cancelled,
		String owner, String action, List<String> notes) {

	public static final MessageFacts NONE = new MessageFacts(null, null, null, null, false, false, null, null, List.of());

	public boolean isEmpty() {
		return deadline == null && when == null && movedFrom == null && movedTo == null && !cancelled && owner == null && action == null;
	}

	/** One line for a DM or an explanation, e.g. "📌 Deadline: Friday 5pm IST · Owner: C"; empty when there's nothing. */
	public String line() {
		if (isEmpty()) {
			return "";
		}
		List<String> parts = new ArrayList<>();
		if (deadline != null) {
			parts.add("Deadline: " + safe(deadline));
		}
		if (when != null) {
			parts.add("When: " + safe(when));
		}
		if (movedFrom != null) {
			parts.add("Moved: " + safe(movedFrom) + " → " + safe(movedTo));
		}
		else if (movedTo != null) {
			parts.add((postponed ? "Postponed to: " : "Moved to: ") + safe(movedTo));
		}
		if (cancelled) {
			parts.add("Cancelled");
		}
		if (owner != null) {
			parts.add("Owner: " + safe(owner));
		}
		if (action != null) {
			parts.add("Action: " + safe(action));
		}
		return "📌 " + String.join(" · ", parts) + (notes.isEmpty() ? "" : " (" + String.join(", ", notes) + ")");
	}

	/** As written, but it can't ping anyone or break markdown links. */
	private static String safe(String s) {
		return s.replace("@", "@\u200b").replace("[", "(").replace("]", ")").replace("`", "'");
	}
}
