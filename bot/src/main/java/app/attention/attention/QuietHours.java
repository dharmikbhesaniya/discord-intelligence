package app.attention.attention;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

/** Is a moment inside a member's quiet hours (their time zone, overnight ranges allowed)? */
final class QuietHours {

	private QuietHours() {
	}

	static boolean inside(LocalTime start, LocalTime end, String zone, Instant now) {
		if (start == null || end == null) {
			return false;
		}
		LocalTime t = now.atZone(ZoneId.of(zone)).toLocalTime();
		return start.isBefore(end) ? !t.isBefore(start) && t.isBefore(end) : !t.isBefore(start) || t.isBefore(end);
	}
}
