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
		return compose(eventType, guildName, channelId, threadId, text, reasons, null);
	}

	/**
	 * @param jumpUrl link to the exact message: the headline and the quoted text become clickable and open it in Discord
	 *                (the channel mention only opens the channel). Null = no links.
	 */
	static String compose(String eventType, String guildName, long channelId, Long threadId, String text, List<String> reasons,
			String jumpUrl) {
		return compose(eventType, guildName, channelId, threadId, text, reasons, jumpUrl, null);
	}

	/** @param summary one plain line written by the optional AI for a long message (P68), or null */
	static String compose(String eventType, String guildName, long channelId, Long threadId, String text, List<String> reasons,
			String jumpUrl, String summary) {
		String label = EventTypes.LABELS.getOrDefault(eventType, "Message");
		String where = "<#" + (threadId != null ? threadId : channelId) + ">";
		String preview = text == null || text.isBlank() ? "_(the message text is no longer stored)_"
				: jumpUrl == null ? quote(truncate(text)) : quotedLink(truncate(text), jumpUrl);
		String headline = jumpUrl == null ? "**" + label + "**" : "**[" + label + "](<" + jumpUrl + ">)**";
		String why = explain(reasons);
		String inShort = summary == null || summary.isBlank() ? "" : "✨ **In short (AI):** " + summary + "\n";
		String facts = app.attention.text.FactExtractor.extract(text).line();                 // DEV-10, as written
		String format = "%s %s in %s · %s\n%s%s%s\n-# Why you're seeing this: %s";
		String dm = format.formatted(ICON.getOrDefault(eventType, "💬"), headline, where, guildName, inShort, preview,
				facts.isEmpty() ? "" : "\n" + facts, why);
		if (dm.length() > MAX_CHARS && jumpUrl != null && text != null && !text.isBlank()) {
			// DEV-20: every quoted line is a link, so a message of many short lines can pass Discord's limit. Quote it plainly
			// instead; the headline and the "Open message" button still link to it.
			dm = format.formatted(ICON.getOrDefault(eventType, "💬"), headline, where, guildName, inShort,
					quote(truncate(text).replace("[", "(").replace("]", ")")), facts.isEmpty() ? "" : "\n" + facts, why);
		}
		return dm.length() <= MAX_CHARS ? dm : dm.substring(0, MAX_CHARS - 1) + "…";
	}

	/** Each quoted line is a link to the message; brackets are replaced so member text can't break or fake the link. */
	private static String quotedLink(String s, String jumpUrl) {
		StringBuilder sb = new StringBuilder();
		for (String line : s.split("\n")) {
			String safe = line.replace("@", "@​").replace("[", "(").replace("]", ")").replace("](", ")(").strip();
			if (sb.length() > 0) {
				sb.append('\n');
			}
			sb.append("> ").append(safe.isEmpty() ? "" : "[" + safe + "](<" + jumpUrl + ">)");
		}
		return sb.toString();
	}

	static final int ITEM_PREVIEW_CHARS = 80;

	/** One more urgent item carried in a combined DM (P59). */
	record Item(String eventType, long channelId, Long threadId, String text, String jumpUrl, boolean update) {
	}

	/** The main notification followed by one line per other queued urgent item; stays within Discord's 2,000 characters. */
	static final int MAX_CHARS = DmSender.MAX_CHARS;

	/** @param included how many of the items fit; the rest stay queued for the member's next DM (DEV-20) */
	record Combined(String text, int included) {
	}

	/** The main notification followed by one line per other queued urgent item, as many as fit Discord's 2,000 characters. */
	static Combined combine(String main, List<Item> items) {
		List<String> lines = new ArrayList<>();
		int length = main.length();
		for (Item i : items) {
			String preview = i.text() == null || i.text().isBlank() ? "" : ": " + inline(i.text());
			String line = "\n• " + ICON.getOrDefault(i.eventType(), "💬") + (i.update() ? " Updated: " : " ")
					+ EventTypes.LABELS.getOrDefault(i.eventType(), "Message")
					+ " in <#" + (i.threadId() != null ? i.threadId() : i.channelId()) + ">"
					+ preview + (i.jumpUrl() == null ? " · shared summary" : " · [open](<" + i.jumpUrl() + ">)");
			if (length + line.length() + alsoUrgent(lines.size() + 1).length() > MAX_CHARS) {
				break;                                                         // keep the order: later items wait for the next DM
			}
			lines.add(line);
			length += line.length();
		}
		if (lines.isEmpty()) {
			return new Combined(main, 0);
		}
		return new Combined(main + alsoUrgent(lines.size()) + String.join("", lines), lines.size());
	}

	private static String alsoUrgent(int n) {
		return "\n\n**Also urgent (" + n + " more):**";
	}

	private static String inline(String s) {
		String one = s.replace("\n", " ").replace("@", "@​").replace("[", "(").replace("]", ")");
		return one.length() <= ITEM_PREVIEW_CHARS ? one : one.substring(0, ITEM_PREVIEW_CHARS - 1).stripTrailing() + "…";
	}

	/**
	 * A shared alert (P64) for a member who can't open the channel: kind of message, channel name, topics and why — never
	 * the message text or a link.
	 */
	static String composeShared(String eventType, String guildName, String channelName, List<String> rawReasons) {
		List<String> reasons = app.attention.candidates.SharedAlerts.safeReasons(rawReasons);   // DEV-04, also for older rows
		String label = EventTypes.LABELS.getOrDefault(eventType, "Message");
		List<String> topics = reasons.stream().filter(r -> r.startsWith("TOPIC:")).map(r -> r.substring(6)).distinct().toList();
		return "%s **%s** reported in **#%s** · %s%s\n_Shared by your server's admins with a role you have. You can't open this channel, so only a summary is shown._\n-# Why you're seeing this: %s"
				.formatted(ICON.getOrDefault(eventType, "💬"), label, channelName, guildName,
						topics.isEmpty() ? "" : " · topic " + String.join(", ", topics), explain(reasons));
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
				case "OWN_SETTINGS" -> "one of your own settings";
				case "CUSTOM_NOTIFY", "CUSTOM_RULE", "CUSTOM_DIGEST" -> "your rule “" + detail + "”";
				case "CORROBORATED" -> detail + " people reported this in the last 30 minutes";
				case "CUSTOM_KIND" -> "you follow “" + detail + "”";
				case "MEANING" -> "it's about “" + detail + "” (matched by Jev)";
				case "AI_CLOSE_CALL_UP" -> "Jev judged it needs your attention now";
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
