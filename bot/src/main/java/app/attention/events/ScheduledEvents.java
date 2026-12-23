package app.attention.events;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * DEV-27: a Discord scheduled event as a journal item: its id is the "message" id, its channel the event's voice or stage
 * channel (whose access decides who may hear about it), and its text says what happened in plain words. Changes are edits,
 * so a member who was told about the event can be told it moved or was cancelled. External events (no channel) are not
 * used: there's no channel to check access against.
 */
public final class ScheduledEvents {

	static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'");

	private ScheduledEvents() {
	}

	public record Info(long guildId, long eventId, long channelId, long creatorId, String name, String description, OffsetDateTime start,
			boolean ageRestricted) {

		public Info(long guildId, long eventId, long channelId, long creatorId, String name, String description, OffsetDateTime start) {
			this(guildId, eventId, channelId, creatorId, name, description, start, false);
		}
	}

	public static IncomingMessage created(Info e) {
		return item(e, "Scheduled event: " + e.name() + "\nStarts: " + when(e.start()) + details(e), null);
	}

	/** Its start time changed: written so the facts read "moved from … to …". */
	public static IncomingMessage changed(Info e, OffsetDateTime oldStart, OffsetDateTime newStart) {
		return item(e, "Scheduled event: " + e.name() + "\nmoved from " + when(oldStart) + " to " + when(newStart) + details(e),
				OffsetDateTime.now(ZoneOffset.UTC));
	}

	/** Its name or description changed. */
	public static IncomingMessage updated(Info e) {
		return item(e, "Scheduled event updated: " + e.name() + "\nStarts: " + when(e.start()) + details(e), OffsetDateTime.now(ZoneOffset.UTC));
	}

	public static IncomingMessage cancelled(Info e) {
		return item(e, "Scheduled event cancelled: " + e.name() + " (was " + when(e.start()) + ")", OffsetDateTime.now(ZoneOffset.UTC));
	}

	static String when(OffsetDateTime t) {
		return t == null ? "time not set" : t.withOffsetSameInstant(ZoneOffset.UTC).format(WHEN);
	}

	private static String details(Info e) {
		return e.description() == null || e.description().isBlank() ? "" : "\n" + e.description().strip();
	}

	private static IncomingMessage item(Info e, String text, OffsetDateTime editedAt) {
		return new IncomingMessage(e.guildId(), e.channelId(), null, e.eventId(), e.creatorId(), false, null, false,
				OffsetDateTime.now(ZoneOffset.UTC), editedAt, text, List.of(), List.of(), false, null, 0, 0, 0,
				IncomingMessage.Origin.SCHEDULED_EVENT, new IncomingMessage.Extras(List.of(), List.of(), List.of(), e.ageRestricted()));
	}
}
