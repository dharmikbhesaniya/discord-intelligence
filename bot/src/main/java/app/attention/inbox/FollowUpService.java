package app.attention.inbox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongPredicate;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.authorization.MemberAccess;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentChanged;
import app.attention.events.JournalReader;
import app.attention.events.JournaledMessage;
import app.attention.profile.EventTypes;
import app.attention.text.FactExtractor;
import app.attention.text.MessageFacts;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DEV-26: a member's follow-ups and incident timelines, across their servers. Built only from messages they got a decision
 * for and can still open, and only from what those messages say (facts as written, an explicit @mention). Nothing is
 * guessed (no owner, date or time zone is filled in) and nothing is done on the member's behalf: Done and Dismiss are
 * their own marks.
 */
@Service
public class FollowUpService {

	/** How far back follow-ups and timelines look. */
	public static final int DAYS = 14;
	static final int PER_SERVER_SCAN = 500;
	static final Set<String> REQUESTS = Set.of("DIRECT_REQUEST", "TASK");
	static final Set<String> SEVERE = Set.of("INCIDENT", "SECURITY_ALERT");
	public static final Set<String> STATES = Set.of("OPEN", "DONE", "DISMISSED");

	/**
	 * @param kinds    ASKS_YOU (a request or task that @mentions the member), DEADLINE, ACTION, CHANGE (cancelled or moved)
	 * @param evidence why, in plain words; "as written" marks text copied from the message, "detected" what the rules judged
	 * @param state    OPEN, DONE or DISMISSED (the member's own mark)
	 */
	public record FollowUp(long guildId, DecisionView decision, JournaledMessage message, List<String> kinds, List<String> evidence,
			String state) {
	}

	/** @param label reported, update or fixed */
	public record Entry(String label, JournaledMessage message) {
	}

	/** @param confirmedBy how many people reported it (when it was treated as confirmed), or null */
	public record Timeline(long guildId, UUID clusterId, String eventType, String state, List<Entry> entries, Integer confirmedBy) {
	}

	public record Result(List<FollowUp> items, List<Timeline> incidents, List<InboxService.Unavailable> unavailable) {
	}

	private final InboxService inbox;
	private final DecisionQueries decisions;
	private final JournalReader journal;
	private final MemberAccess access;
	private final JdbcClient jdbc;

	FollowUpService(InboxService inbox, DecisionQueries decisions, JournalReader journal, MemberAccess access, JdbcClient jdbc) {
		this.inbox = inbox;
		this.decisions = decisions;
		this.journal = journal;
		this.access = access;
		this.jdbc = jdbc;
	}

	/** @param includeClosed also items the member marked done or dismissed */
	public Result followUps(long userId, LongPredicate stillMember, boolean includeClosed) {
		InboxService.Servers servers = inbox.usableServers(userId, stillMember, null);
		List<FollowUp> items = new ArrayList<>();
		List<Timeline> incidents = new ArrayList<>();
		for (long g : servers.usable()) {
			Map<Long, InboxService.Item> byMessage = new LinkedHashMap<>();       // newest decision per message
			List<DecisionView> alerted = new ArrayList<>();
			for (int offset = 0; offset < PER_SERVER_SCAN; offset += 50) {
				List<DecisionView> batch = decisions.recentForFollowUps(g, userId, DAYS, 50, offset);
				for (DecisionView d : batch) {
					inbox.visibleItem(d).ifPresent(i -> byMessage.putIfAbsent(i.message().messageId(), i));
					if ("IMMEDIATE".equals(d.outcome()) && SEVERE.contains(d.eventType())) {
						alerted.add(d);
					}
				}
				if (batch.size() < 50) {
					break;
				}
			}
			Map<Long, String> states = states(g, userId);
			for (InboxService.Item i : byMessage.values()) {
				followUp(userId, i, states.getOrDefault(i.message().messageId(), "OPEN"))
						.filter(f -> includeClosed || "OPEN".equals(f.state())).ifPresent(items::add);
			}
			incidents.addAll(timelines(userId, g, alerted));
		}
		items.sort(Comparator.comparing((FollowUp f) -> f.decision().createdAt()).reversed());
		return new Result(List.copyOf(items), List.copyOf(incidents), servers.unavailable());
	}

	/** What a message asks of the member, as written; empty when it's not a follow-up. */
	Optional<FollowUp> followUp(long userId, InboxService.Item i, String state) {
		JournaledMessage m = i.message();
		MessageFacts facts = m.text() == null ? MessageFacts.NONE : FactExtractor.extract(m.text());
		List<String> kinds = new ArrayList<>();
		List<String> evidence = new ArrayList<>();
		String type = i.decision().eventType();
		if (REQUESTS.contains(type) && m.mentionedUsers().contains(userId)) {
			kinds.add("ASKS_YOU");
			evidence.add("you were @mentioned in a " + EventTypes.LABELS.getOrDefault(type, type).toLowerCase()
					+ " (the kind of message was detected by the rules)");
		}
		if (facts.deadline() != null) {
			kinds.add("DEADLINE");
			evidence.add("Deadline (as written): " + facts.deadline() + (facts.notes().isEmpty() ? "" : " (" + String.join(", ", facts.notes()) + ")"));
		}
		if (facts.action() != null) {
			kinds.add("ACTION");
			evidence.add("Action (as written): " + facts.action() + " · "
					+ (facts.owner() == null ? "no owner stated" : "Owner (as written): " + facts.owner()));
		}
		if (facts.cancelled() || facts.movedTo() != null) {
			kinds.add("CHANGE");
			evidence.add(facts.cancelled() ? "Cancelled (as written)"
					: facts.movedFrom() != null ? "Moved (as written): " + facts.movedFrom() + " → " + facts.movedTo()
					: "Moved to (as written): " + facts.movedTo());
		}
		return kinds.isEmpty() ? Optional.empty()
				: Optional.of(new FollowUp(i.decision().guildId(), i.decision(), m, List.copyOf(kinds), List.copyOf(evidence), state));
	}

	/** One timeline per incident the member was alerted about: the messages in it they can open, oldest first. */
	private List<Timeline> timelines(long userId, long guildId, List<DecisionView> alerted) {
		Map<UUID, Integer> clusters = new LinkedHashMap<>();
		for (DecisionView d : alerted) {
			decisions.clusterOf(d.decisionId()).ifPresent(c -> {
				Integer confirmed = d.reasons().stream().filter(r -> r.startsWith("CORROBORATED:")).map(r -> Integer.valueOf(r.substring(13)))
						.findFirst().orElse(null);
				clusters.merge(c, confirmed == null ? 0 : confirmed, Math::max);
			});
		}
		List<Timeline> out = new ArrayList<>();
		for (var c : clusters.entrySet()) {
			decisions.cluster(c.getKey()).filter(v -> v.guildId() == guildId).ifPresent(v -> {
				List<Entry> entries = new ArrayList<>();
				for (JournaledMessage m : journal.clusterMessages(v.clusterId())) {
					if (journal.isDeleted(m.messageId()) || !access.canView(guildId, userId, m.channelId(), m.threadId()).allowed()) {
						continue;                                                // never shown, never counted
					}
					boolean fix = v.resolvedAt() != null && m.createdAt() != null && m.createdAt().isEqual(v.resolvedAt());
					entries.add(new Entry(entries.isEmpty() ? "reported" : fix ? "fixed" : "update", m));
				}
				if (!entries.isEmpty()) {
					out.add(new Timeline(guildId, v.clusterId(), v.eventType(), v.state(), List.copyOf(entries),
							c.getValue() == 0 ? null : c.getValue()));
				}
			});
		}
		return out;
	}

	/** The member's own mark; only for a message that is one of their follow-ups now. */
	@Transactional
	public void setState(long userId, long guildId, long messageId, String state) {
		if (state == null || !STATES.contains(state)) {
			throw new UserError("State must be OPEN, DONE or DISMISSED.");
		}
		boolean theirs = false;
		for (int offset = 0; offset < PER_SERVER_SCAN && !theirs; offset += 50) {
			List<DecisionView> batch = decisions.recentForFollowUps(guildId, userId, DAYS, 50, offset);
			for (DecisionView d : batch) {
				Optional<InboxService.Item> i = inbox.visibleItem(d).filter(x -> x.message().messageId() == messageId);
				if (i.isPresent() && followUp(userId, i.get(), "OPEN").isPresent()) {
					theirs = true;
					break;
				}
			}
			if (batch.size() < 50) {
				break;
			}
		}
		if (!theirs) {
			throw new UserError("That message isn't one of your follow-ups.");
		}
		if ("OPEN".equals(state)) {
			jdbc.sql("delete from follow_up_state where guild_id = ? and user_id = ? and message_id = ?").params(guildId, userId, messageId).update();
		}
		else {
			jdbc.sql("""
					insert into follow_up_state (guild_id, user_id, message_id, state) values (?, ?, ?, ?)
					on conflict (guild_id, user_id, message_id) do update set state = excluded.state, updated_at = now()""")
					.params(guildId, userId, messageId, state).update();
		}
	}

	private Map<Long, String> states(long guildId, long userId) {
		Map<Long, String> out = new HashMap<>();
		jdbc.sql("select message_id, state from follow_up_state where guild_id = ? and user_id = ?").params(guildId, userId)
				.query((rs, n) -> out.put(rs.getLong(1), rs.getString(2))).list();
		return out;
	}

	/** V-PRIV-03: /attention forget removes the member's marks in that server. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			jdbc.sql("delete from follow_up_state where guild_id = ? and user_id = ?").params(e.guildId(), e.userId()).update();
		}
	}
}
