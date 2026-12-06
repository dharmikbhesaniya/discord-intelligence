package app.attention.enrollment;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

import app.attention.discordadapter.UserError;

/** Digest time, quiet hours, time zone and hourly cap as entered in the notifications form (V-CFG-03). */
record Schedule(LocalTime digestTime, LocalTime quietStart, LocalTime quietEnd, String timezone, int hourlyCap) {

	static Schedule parse(String digest, String quiet, String timezone, String cap) {
		LocalTime digestTime = time(digest, "Digest time");
		LocalTime quietStart = null;
		LocalTime quietEnd = null;
		if (quiet != null && !quiet.isBlank()) {
			String[] parts = quiet.split("-");
			if (parts.length != 2) {
				throw new UserError("Quiet hours must look like 23:00-08:00 (or leave it empty).");
			}
			quietStart = time(parts[0], "Quiet hours start");
			quietEnd = time(parts[1], "Quiet hours end");
			if (quietStart.equals(quietEnd)) {
				throw new UserError("Quiet hours start and end can't be the same.");
			}
		}
		String zone = timezone == null ? "" : timezone.strip();
		try {
			ZoneId.of(zone);
		}
		catch (DateTimeException e) {
			throw new UserError("Unknown time zone '" + zone + "'. Use a name like Europe/Berlin, Asia/Kolkata or UTC.");
		}
		int hourly;
		try {
			hourly = Integer.parseInt(cap.strip());
		}
		catch (NumberFormatException e) {
			throw new UserError("Max notifications per hour must be a whole number.");
		}
		if (hourly < 1 || hourly > 30) {
			throw new UserError("Max notifications per hour must be between 1 and 30.");
		}
		return new Schedule(digestTime, quietStart, quietEnd, zone, hourly);
	}

	private static LocalTime time(String raw, String field) {
		try {
			return LocalTime.parse(raw == null ? "" : raw.strip());
		}
		catch (DateTimeParseException e) {
			throw new UserError(field + " must be a 24-hour time like 17:00.");
		}
	}
}
