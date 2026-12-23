package app.attention.inbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.authorization.MemberAccess;
import app.attention.events.JournalReader;
import app.attention.events.JournaledMessage;
import org.springframework.stereotype.Service;

/**
 * The member's recent notifications in one server (F10). Every item is re-checked when shown (auth #3,
 * V-AUTH-08): deleted messages and anything the member can no longer see are hidden silently.
 */
@Service
public class InboxService {

	public static final int DAYS = 7;
	public static final int PAGE_SIZE = 8;

	public record Item(DecisionView decision, JournaledMessage message) {
	}

	private final DecisionQueries decisions;
	private final JournalReader journal;
	private final MemberAccess access;
	private final app.attention.guild.GuildService guilds;
	private final app.attention.delivery.DeliveryService deliveries;

	InboxService(DecisionQueries decisions, JournalReader journal, MemberAccess access, app.attention.guild.GuildService guilds,
			app.attention.delivery.DeliveryService deliveries) {
		this.deliveries = deliveries;
		this.decisions = decisions;
		this.journal = journal;
		this.access = access;
		this.guilds = guilds;
	}

	/** Page {@code page} (0-based) of visible items, newest first. Scans further back when items are filtered out. */
	public List<Item> page(long guildId, long userId, int page) {
		List<Item> visible = new ArrayList<>();
		int offset = 0;
		int needed = (page + 1) * PAGE_SIZE;
		while (visible.size() < needed) {
			List<DecisionView> batch = decisions.recent(guildId, userId, DAYS, 50, offset);
			if (batch.isEmpty()) {
				break;
			}
			for (DecisionView d : batch) {
				visibleItem(d).ifPresent(visible::add);
			}
			offset += batch.size();
		}
		int from = Math.min(page * PAGE_SIZE, visible.size());
		return visible.subList(from, Math.min(from + PAGE_SIZE, visible.size()));
	}

	/** One decision, if the message still exists and the member can still see it. */
	public Optional<Item> visibleItem(DecisionView d) {
		return journal.find(d.eventId())
				.filter(m -> !journal.isDeleted(m.messageId()))
				.filter(m -> access.canView(d.guildId(), d.userId(), m.channelId(), m.threadId()).allowed())
				.map(m -> new Item(d, m));
	}

	/** Delivery-only visibility: old revisions remain available in the historical inbox. */
	public Optional<Item> currentDeliveryItem(DecisionView d, app.attention.guild.GuildPolicy policy) {
		return visibleItem(d)
				.filter(i -> i.message().guildId() == d.guildId())
				.filter(i -> journal.isCurrentRevision(i.message().messageId(), i.message().revision()))
				.filter(i -> policy.reads(i.message().channelId(),
						access.sourcePrivate(d.guildId(), i.message().channelId(), i.message().threadId()).orElse(true)));
	}

	/**
	 * Whether "Why?" may explain this decision: the member can see the message, or it reached them as an admin-approved
	 * shared alert (P64) and the message still exists and the share still holds now: the channel is still shared with a
	 * role the member still has (DEV-04). The explanation never contains message text.
	 */
	public boolean explainable(DecisionView d) {
		if (visibleItem(d).isPresent()) {
			return true;
		}
		return d.reasons().stream().anyMatch(r -> r.startsWith("SHARED_ALERT:"))
				&& journal.find(d.eventId()).filter(m -> !journal.isDeleted(m.messageId()))
						.filter(m -> {
							java.util.Set<Long> shared = guilds.shareRoles(d.guildId(), m.channelId());
							return access.roleIds(d.guildId(), d.userId()).stream().anyMatch(shared::contains);
						}).isPresent();
	}

	/** Plain-language explanation of one decision (reusing the same rules as /attention why and DM Why?). */
	public String explain(DecisionView d) {
		// DEV-10: the message's key facts, as written — only for members who can open it (never a shared alert, DEV-04).
		String facts = visibleItem(d).map(i -> app.attention.text.FactExtractor.extract(i.message().text()).line()).orElse("");
		return Explanations.explain(d, deliveries.status(d.decisionId())) + (facts.isEmpty() ? "" : "\n" + facts);
	}

	static String line(Item i) {
		return line(i, null);
	}

	/** @param summary one plain line written by the optional AI for a long message (P68), shown instead of the cut-off text */
	static String line(Item i, String summary) {
		String text = i.message().text() == null ? "(text no longer stored)" : i.message().text().replace('\n', ' ');
		if (summary != null && !summary.isBlank()) {
			text = "✨ " + summary;
		}
		else if (text.length() > 90) {
			text = text.substring(0, 89).stripTrailing() + "…";
		}
		String where = "<#" + (i.message().threadId() != null ? i.message().threadId() : i.message().channelId()) + ">";
		// DEV-20: member text can't ping anyone or pose as a link (the only link is "open", to the message itself).
		String safe = text.replace("@", "@​").replace("[", "(").replace("]", ")");
		return "• %s %s — %s · [open](%s)".formatted(icon(i.decision().eventType()), safe, where, i.message().jumpUrl());
	}

	static String icon(String type) {
		return switch (type) {
			case "INCIDENT" -> "🔴";
			case "SECURITY_ALERT" -> "🛡️";
			case "DEADLINE" -> "⏰";
			case "DIRECT_REQUEST" -> "🙋";
			case "MEETING" -> "📅";
			case "DECISION" -> "✅";
			case "RELEASE" -> "🚀";
			case "TASK" -> "📌";
			case "EVENT" -> "🎉";
			case "ANNOUNCEMENT" -> "📣";
			default -> "💬";
		};
	}
}
