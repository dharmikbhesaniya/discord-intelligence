package app.attention.attention;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

/** Is a moment inside a member's quiet hours (their time zone, overnight ranges allowed)? */
public final class QuietHours {

	private QuietHours() {
	}

	public static boolean inside(LocalTime start, LocalTime end, String zone, Instant now) {
		if (start == null || end == null) {
			return false;
		}
		LocalTime t = now.atZone(ZoneId.of(zone)).toLocalTime();
		return start.isBefore(end) ? !t.isBefore(start) && t.isBefore(end) : !t.isBefore(start) || t.isBefore(end);
	}

	/** DEV-28: when the quiet hours that contain {@code now} end (the next end time in the member's time zone). */
	public static Instant endAfter(LocalTime end, String zone, Instant now) {
		var local = now.atZone(ZoneId.of(zone));
		var candidate = local.toLocalDate().atTime(end).atZone(ZoneId.of(zone));
		return (candidate.toInstant().isAfter(now) ? candidate : candidate.plusDays(1)).toInstant();
	}
}
