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
	private final app.attention.enrollment.EnrollmentService enrollments;
	private final org.springframework.jdbc.core.simple.JdbcClient jdbc;

	InboxService(DecisionQueries decisions, JournalReader journal, MemberAccess access, app.attention.guild.GuildService guilds,
			app.attention.delivery.DeliveryService deliveries, app.attention.enrollment.EnrollmentService enrollments,
			org.springframework.jdbc.core.simple.JdbcClient jdbc) {
		this.jdbc = jdbc;
		this.deliveries = deliveries;
		this.enrollments = enrollments;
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

	/**
	 * DEV-25: what to show in the cross-server inbox.
	 *
	 * @param guildId   one server, or null for all
	 * @param eventType one kind of message, or null for all
	 * @param outcome   IMMEDIATE, DIGEST or INBOX, or null for all
	 * @param days      how far back, 1 to {@link #DAYS}
	 */
	public record Filter(Long guildId, String eventType, String outcome, int days, String text, String topic, boolean savedOnly) {

		public static final Filter ANY = new Filter(null, null, null, DAYS);
		/** DEV-29: search words, at least 2 and at most 100 characters. */
		public static final int MIN_SEARCH = 2, MAX_SEARCH = 100;

		public Filter {
			days = Math.max(1, Math.min(DAYS, days));
			text = text == null || text.isBlank() ? null : text.strip();
			topic = topic == null || topic.isBlank() ? null : topic.strip();
			if (text != null && (text.length() < MIN_SEARCH || text.length() > MAX_SEARCH)) {
				throw new app.attention.discordadapter.UserError("Search for 2 to 100 characters.");
			}
		}

		public Filter(Long guildId, String eventType, String outcome, int days) {
			this(guildId, eventType, outcome, days, null, null, false);
		}

		/**
		 * DEV-29: also words in the message text (case-insensitive; only text the bot still keeps), a topic it matched, and
		 * only the member's saved items (those are kept past the inbox's 7 days, as long as the message is).
		 */
		public Filter withSearch(String words, String topicId, boolean saved) {
			return new Filter(guildId, eventType, outcome, days, words, topicId, saved);
		}
	}

	/** A server the member has settings in but can't use now: LEFT, BOT_REMOVED or NOT_A_MEMBER. Its items aren't shown. */
	public record Unavailable(long guildId, String reason) {
	}

	public record Everywhere(List<Item> items, boolean hasMore, List<Unavailable> unavailable) {
	}

	/** DEV-25: items per page in the cross-server inbox. */
	public static final int EVERYWHERE_PAGE_SIZE = 20;
	/** At most this many recent decisions are read per server for one page. */
	static final int PER_SERVER_SCAN = 500;

	/**
	 * DEV-25: one inbox across the member's servers, newest first. Only servers where they opted in (or paused) and the bot
	 * is still installed, and where {@code stillMember} says they still are; every item is checked exactly as in the
	 * per-server inbox (message still there, the member can still open it). Nothing from one server is used in another.
	 */
	public Everywhere everywhere(long userId, java.util.function.LongPredicate stillMember, Filter f, int page) {
		List<Item> all = new ArrayList<>();
		Servers servers = usableServers(userId, stillMember, f.guildId());
		for (long g : servers.usable()) {
			if (f.savedOnly()) {
				for (long messageId : savedMessages(userId, g)) {
					decisions.latestFor(userId, messageId).filter(d -> d.guildId() == g).filter(d -> matches(f, d)).flatMap(this::visibleItem)
							.filter(i -> searched(f, i)).ifPresent(all::add);
				}
				continue;
			}
			for (int offset = 0; offset < PER_SERVER_SCAN; offset += 50) {
				List<DecisionView> batch = decisions.recent(g, userId, f.days(), 50, offset);
				for (DecisionView d : batch) {
					if (matches(f, d)) {
						visibleItem(d).filter(i -> searched(f, i)).ifPresent(all::add);
					}
				}
				if (batch.size() < 50) {
					break;
				}
			}
		}
		all.sort(java.util.Comparator.comparing((Item i) -> i.decision().createdAt()).reversed());
		int from = Math.min(Math.max(0, page) * EVERYWHERE_PAGE_SIZE, all.size());
		int to = Math.min(from + EVERYWHERE_PAGE_SIZE, all.size());
		return new Everywhere(List.copyOf(all.subList(from, to)), to < all.size(), servers.unavailable());
	}

	private static boolean matches(Filter f, DecisionView d) {
		return (f.eventType() == null || f.eventType().equals(d.eventType())) && (f.outcome() == null || f.outcome().equals(d.outcome()))
				&& (f.topic() == null || d.reasons().stream().anyMatch(r -> r.equalsIgnoreCase("TOPIC:" + f.topic())));
	}

	/** DEV-29: the search words appear in the text the bot still keeps (never searched once the text has expired). */
	private static boolean searched(Filter f, Item i) {
		return f.text() == null || (i.message().text() != null
				&& i.message().text().toLowerCase(java.util.Locale.ROOT).contains(f.text().toLowerCase(java.util.Locale.ROOT)));
	}

	/** DEV-29: the member's saved messages in this server, newest saved first. */
	private List<Long> savedMessages(long userId, long guildId) {
		return jdbc.sql("select message_id from saved_item where guild_id = ? and user_id = ? order by saved_at desc limit 500")
				.params(guildId, userId).query(Long.class).list();
	}

	/** The member's servers that can be shown now, and those that can't (with why). */
	public record Servers(List<Long> usable, List<Unavailable> unavailable) {
	}

	/**
	 * DEV-25/26: the servers a cross-server page may include: the member opted in (or paused), the bot is still installed,
	 * and {@code stillMember} (Discord membership) holds. The others are named with a reason.
	 */
	public Servers usableServers(long userId, java.util.function.LongPredicate stillMember, Long onlyGuild) {
		List<Long> usable = new ArrayList<>();
		List<Unavailable> unavailable = new ArrayList<>();
		for (app.attention.enrollment.Enrollment e : enrollments.allFor(userId)) {
			long g = e.guildId();
			if (onlyGuild != null && onlyGuild != g) {
				continue;
			}
			if (e.status() == app.attention.enrollment.Enrollment.Status.LEFT) {
				unavailable.add(new Unavailable(g, "LEFT"));
			}
			else if (guilds.activePolicy(g).isEmpty()) {
				unavailable.add(new Unavailable(g, "BOT_REMOVED"));
			}
			else if (!stillMember.test(g)) {
				unavailable.add(new Unavailable(g, "NOT_A_MEMBER"));
			}
			else {
				usable.add(g);
			}
		}
		return new Servers(List.copyOf(usable), List.copyOf(unavailable));
	}

	/** One decision, if the message still exists and the member can still see it. */
	public Optional<Item> visibleItem(DecisionView d) {
		return journal.find(d.eventId())
				.filter(m -> !journal.isDeleted(m.messageId()))
				.filter(m -> access.canView(d.guildId(), d.userId(), m.channelId(), m.threadId()).allowed())
				.filter(m -> ageAllowed(d.guildId(), d.userId(), m.channelId()))
				.map(m -> new Item(d, m));
	}

	/** Age-restricted (NSFW) channel items: shown only while the server allows them and the member turned them on. */
	private boolean ageAllowed(long guildId, long userId, long channelId) {
		if (!access.ageRestricted(guildId, channelId).orElse(false)) {
			return true;
		}
		return guilds.activePolicy(guildId).map(p -> p.sources().ageRestricted()).orElse(false)
				&& enrollments.find(guildId, userId).map(app.attention.enrollment.Enrollment::ageRestrictedOptIn).orElse(false);
	}

	/** Delivery-only visibility: old revisions remain available in the historical inbox. */
	public Optional<Item> currentDeliveryItem(DecisionView d, app.attention.guild.GuildPolicy policy) {
		return visibleItem(d)
				.filter(i -> i.message().guildId() == d.guildId())
				.filter(i -> journal.isCurrentRevision(i.message().messageId(), i.message().revision()))
				.filter(i -> policy.readsSource(i.message().channelId(),
						access.sourcePrivate(d.guildId(), i.message().channelId(), i.message().threadId()).orElse(true), i.message().origin()));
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
