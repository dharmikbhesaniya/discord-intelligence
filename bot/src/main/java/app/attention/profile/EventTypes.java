package app.attention.profile;

import java.util.LinkedHashMap;
import java.util.Map;

/** The V1 event taxonomy (contracts common.schema.json eventType) with member-facing labels. */
public final class EventTypes {

	/** Ordered as shown in menus; OTHER is not selectable. */
	public static final Map<String, String> LABELS;

	static {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("INCIDENT", "Incidents & outages");
		m.put("SECURITY_ALERT", "Security alerts");
		m.put("DIRECT_REQUEST", "Requests to me / reviews");
		m.put("TASK", "Tasks & assignments");
		m.put("DEADLINE", "Deadlines");
		m.put("DECISION", "Decisions");
		m.put("MEETING", "Meetings & schedule changes");
		m.put("RELEASE", "Releases & deploys");
		m.put("ANNOUNCEMENT", "Announcements");
		m.put("EVENT", "Events (hackathons, AMAs, workshops)");
		m.put("QUESTION", "Questions");
		m.put("DISCUSSION", "Discussions");
		m.put("SOCIAL", "Social chatter");
		LABELS = java.util.Collections.unmodifiableMap(m);
	}

	private EventTypes() {
	}
}
