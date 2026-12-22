package app.attention.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;


/**
 * DEV-04: what an admin-approved shared alert (P64) may reveal to a member who can't open the channel: the kind of message,
 * the channel, the server, and the member's matching topics or followed kinds. Every other match (a keyword, a rule, an own
 * kind, a meaning match, a mention, an important channel) matched the hidden text itself, so naming it would reveal what the
 * message says; it is shown only as "one of your own settings".
 */
public final class SharedAlerts {

	public static final String SHARED = "SHARED_ALERT";
	public static final String OWN_SETTINGS = "OWN_SETTINGS";
	private static final Set<String> SAFE_MATCHES = Set.of(Reason.TOPIC.name(), Reason.EVENT_TYPE.name());

	private SharedAlerts() {
	}

	/** The reasons a shared alert may name; other decisions' reasons are returned unchanged. */
	public static List<String> safeReasons(List<String> reasons) {
		if (reasons.stream().noneMatch(r -> r.startsWith(SHARED + ":"))) {
			return reasons;
		}
		List<String> out = new ArrayList<>();
		boolean hidden = false;
		for (String r : reasons) {
			String key = r.split(":", 2)[0];
			if (isMatch(key) && !SAFE_MATCHES.contains(key)) {
				hidden = true;
			}
			else if (!r.equals(OWN_SETTINGS)) {
				out.add(r);
			}
			else {
				hidden = true;
			}
		}
		if (hidden) {
			out.add(OWN_SETTINGS);
		}
		return out;
	}

	private static boolean isMatch(String key) {
		for (Reason reason : Reason.values()) {
			if (reason.name().equals(key)) {
				return true;
			}
		}
		return false;
	}
}
