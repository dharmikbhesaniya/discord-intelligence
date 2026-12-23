package app.attention.inbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.attention.attention.DecisionView;
import app.attention.profile.EventTypes;

/** Plain-language explanation of one decision (/attention why, the Why? button). Pure. */
final class Explanations {

	static final Map<String, String> CODES = Map.ofEntries(
			Map.entry("SCORE_IMMEDIATE", "the score was high enough to notify you right away"),
			Map.entry("SCORE_DIGEST", "the score put it in your daily digest"),
			Map.entry("SCORE_INBOX", "the score put it in your inbox"),
			Map.entry("SCORE_SUPPRESS", "the score was too low to show"),
			Map.entry("RULE_ALWAYS", "one of your always-notify keywords matched"),
			Map.entry("NATIVE_PING_DUPLICATE", "Discord already pinged you, so no second notification"),
			Map.entry("LOW_SIGNIFICANCE_CAP", "casual chat is never pushed"),
			Map.entry("LOW_CONFIDENCE_DEFERRED", "I wasn't confident enough to interrupt you"),
			Map.entry("BACKFILL_DEFERRED", "it was older than 15 minutes when processed"),
			Map.entry("QUIET_HOURS_DEFERRED", "it arrived during your quiet hours"),
			Map.entry("COOLDOWN_MERGED", "you were notified about the same thing in the last 15 minutes"),
			Map.entry("HOURLY_CAP_DEFERRED", "you reached your hourly notification limit"),
			Map.entry("DELIVERY_MODE_DEFERRED", "your delivery mode only pushes the most important messages"),
			Map.entry("QUIET_MODE_INBOX", "you chose Quiet mode"),
			Map.entry("RELEVANCE_FLOOR_INBOX", "it matched your own settings, so it's kept in your inbox"),
			Map.entry("RELEVANCE_FLOOR_DIGEST", "it strongly matched your settings, so it's in your digest"),
			Map.entry("CANDIDATE_OVERFLOW", "more than 1000 members matched, so it went to your inbox"),
			Map.entry("EDIT_ALREADY_NOTIFIED", "you were already notified before this edit"),
			Map.entry("AI_CLOSE_CALL_UP", "it was close to the line for a DM, and Jev (the AI that judges close calls) said it needs your attention now"),
			Map.entry("AI_CLOSE_CALL_DOWN", "it was close to the line for a DM, and Jev (the AI that judges close calls) said it can wait for your digest"),
			Map.entry("AI_CLOSE_CALL_PENDING", "it was close to the line for a DM, so it waited in your digest while Jev was asked"));

	static final Map<String, String> OUTCOME = Map.of("IMMEDIATE", "notified right away", "DIGEST", "added to your daily digest",
			"INBOX", "kept in your inbox", "SUPPRESS", "not shown");

	private Explanations() {
	}

	static String explain(DecisionView d) {
		List<String> matched = new ArrayList<>();
		List<String> because = new ArrayList<>();
		for (String r : app.attention.candidates.SharedAlerts.safeReasons(d.reasons())) {   // DEV-04, also for older rows
			String[] kv = r.split(":", 2);
			String detail = kv.length > 1 ? kv[1] : "";
			switch (kv[0]) {
				case "TOPIC" -> matched.add("topic **" + detail + "**");
				case "KEYWORD" -> matched.add("keyword **" + detail + "**");
				case "ALWAYS_KEYWORD" -> matched.add("always-notify keyword **" + detail + "**");
				case "MENTIONED" -> matched.add("you were mentioned");
				case "ROLE_MENTIONED" -> matched.add("a role you have was mentioned");
				case "CHANNEL_HIGH" -> matched.add("a channel you marked important");
				case "EVENT_TYPE" -> matched.add("you follow **" + EventTypes.LABELS.getOrDefault(detail, detail) + "**");
				case "EVERYONE_MENTIONED" -> matched.add("@everyone");
				case "OWN_SETTINGS" -> matched.add("one of your own settings");
				case "CUSTOM_NOTIFY" -> matched.add("your rule **" + detail + "** (notify right away)");
				case "CUSTOM_RULE" -> matched.add("your rule **" + detail + "**");
				case "CUSTOM_KIND" -> matched.add("your own kind of message **" + detail + "**");
				case "MEANING" -> matched.add("it's about **" + detail + "**, which you follow (matched by meaning by Jev, an AI)");
				case "CORROBORATED" -> because.add(detail + " different people reported the same problem within 30 minutes, so it was treated as a confirmed incident");
				case "CANDIDATE_BATCH" -> {
					int n = Integer.parseInt(detail);
					because.add("very many members matched, so this was sent in batch " + n + " of 200 members, about " + (n - 1)
							+ (n == 2 ? " minute" : " minutes") + " after the first");
				}
				case "SHARED_ALERT" -> because.add("your server's admins share urgent alerts from this channel with a role you have");
				default -> {
					String text = CODES.get(kv[0]);
					if (text != null) {
						because.add(text);
					}
				}
			}
		}
		Map<String, Object> c = d.components();
		return """
				**Why you saw this** (%s)
				Kind of message: %s
				It matched: %s
				Decision: %s
				Score %s = 0.35 × relevance %s + 0.45 × max(urgency %s, action %s) + 0.20 × your rules %s · confidence %s
				-# policy v%d · %s"""
				.formatted(OUTCOME.getOrDefault(d.outcome(), d.outcome()), EventTypes.LABELS.getOrDefault(d.eventType(), d.eventType()),
						matched.isEmpty() ? "nothing specific" : String.join(", ", matched), String.join("; ", because),
						d.score().toPlainString(), c.get("R"), c.get("U"), c.get("A"), c.get("X"), c.get("C"), d.policyVersion(),
						modelNote(d.modelVersion()));
	}

	/** The footer's word on AI: none, Jev's judgment on a rule-based decision (meaning match, close call), or its second opinion. */
	static String modelNote(String version) {
		boolean jevJudged = version.endsWith("+jev");
		String base = jevJudged ? version.substring(0, version.length() - "+jev".length()) : version;
		if (base.startsWith("model:")) {
			return base.replace("model:", "AI second opinion: ");
		}
		if (jevJudged) {
			return "rule-based, with a judgment by Jev (AI)";
		}
		return base.equals("rules") ? "rule-based, no AI model" : base;
	}
}
