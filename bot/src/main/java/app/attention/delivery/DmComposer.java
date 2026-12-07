package app.attention.delivery;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.attention.profile.EventTypes;

/** The notification text: what happened, where, a short preview, and why this member sees it (blueprint F4). */
final class DmComposer {

	static final int PREVIEW_CHARS = 200;
	static final Map<String, String> ICON = Map.of("INCIDENT", "🔴", "SECURITY_ALERT", "🛡️", "DEADLINE", "⏰", "DIRECT_REQUEST", "🙋",
			"MEETING", "📅", "DECISION", "✅", "RELEASE", "🚀", "TASK", "📌", "EVENT", "🎉", "ANNOUNCEMENT", "📣");

	private DmComposer() {
	}

	static String compose(String eventType, String guildName, long channelId, Long threadId, String text, List<String> reasons) {
		String label = EventTypes.LABELS.getOrDefault(eventType, "Message");
		String where = "<#" + (threadId != null ? threadId : channelId) + ">";
		String preview = text == null || text.isBlank() ? "_(the message text is no longer stored)_" : quote(truncate(text));
		String why = explain(reasons);
		return "%s **%s** in %s · %s\n%s\n-# Why you're seeing this: %s"
				.formatted(ICON.getOrDefault(eventType, "💬"), label, where, guildName, preview, why);
	}

	static final int ITEM_PREVIEW_CHARS = 80;

	/** One more urgent item carried in a combined DM (P59). */
	record Item(String eventType, long channelId, Long threadId, String text, String jumpUrl, boolean update) {
	}

	/** The main notification followed by one line per other queued urgent item; stays within Discord's 2,000 characters. */
	static String combine(String main, List<Item> items) {
		if (items.isEmpty()) {
			return main;
		}
		StringBuilder sb = new StringBuilder(main).append("\n\n**Also urgent (").append(items.size()).append(" more):**");
		for (Item i : items) {
			String preview = i.text() == null || i.text().isBlank() ? "" : ": " + inline(i.text());
			sb.append("\n• ").append(ICON.getOrDefault(i.eventType(), "💬")).append(i.update() ? " Updated: " : " ")
					.append(EventTypes.LABELS.getOrDefault(i.eventType(), "Message"))
					.append(" in <#").append(i.threadId() != null ? i.threadId() : i.channelId()).append(">")
					.append(preview).append(" · [open](<").append(i.jumpUrl()).append(">)");
		}
		return sb.toString();
	}

	private static String inline(String s) {
		String one = s.replace("\n", " ").replace("@", "@​").replace("[", "(").replace("]", ")");
		return one.length() <= ITEM_PREVIEW_CHARS ? one : one.substring(0, ITEM_PREVIEW_CHARS - 1).stripTrailing() + "…";
	}

	static String explain(List<String> reasons) {
		List<String> parts = new ArrayList<>();
		for (String r : reasons) {
			String[] kv = r.split(":", 2);
			String detail = kv.length > 1 ? kv[1] : "";
			String p = switch (kv[0]) {
				case "ALWAYS_KEYWORD" -> "your always-notify keyword “" + detail + "”";
				case "MENTIONED" -> "you were mentioned";
				case "ROLE_MENTIONED" -> "a role you have was mentioned";
				case "KEYWORD" -> "keyword “" + detail + "”";
				case "TOPIC" -> "topic " + detail;
				case "CHANNEL_HIGH" -> "you marked this channel important";
				case "EVENT_TYPE" -> "you follow " + EventTypes.LABELS.getOrDefault(detail, detail).toLowerCase();
				case "EVERYONE_MENTIONED" -> "@everyone was mentioned";
				default -> null;
			};
			if (p != null && !parts.contains(p)) {
				parts.add(p);
			}
		}
		return parts.isEmpty() ? "it matched your settings" : String.join(", ", parts.subList(0, Math.min(3, parts.size())));
	}

	private static String truncate(String s) {
		return s.length() <= PREVIEW_CHARS ? s : s.substring(0, PREVIEW_CHARS - 1).stripTrailing() + "…";
	}

	private static String quote(String s) {
		// Neutralise mentions and links pings; allowed mentions are empty anyway (V-DLV-05).
		return "> " + s.replace("@", "@​").replace("\n", "\n> ");
	}
}
