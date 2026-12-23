package app.attention.inbox;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import app.attention.attention.DecisionQueries;
import app.attention.attention.QuietHours;
import app.attention.delivery.DmSender;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentChanged;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.JournalReader;
import app.attention.events.JournaledMessage;
import app.attention.guild.GuildService;
import app.attention.text.FactExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DEV-28: "remind me" — one DM at a time the member chose (in their time zone) about a message they can open. Nothing is
 * reminded unless they ask. When it's due it is checked again: a deleted or no-longer-visible message, or one that now says
 * it was cancelled, cancels it; quiet hours move it to their end; Quiet mode keeps it in the inbox (no DM).
 */
@Service
public class ReminderService {

	private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
	public static final Duration MAX_AHEAD = Duration.ofDays(30);

	/** @param at when it's due, in the member's time zone for that server */
	public record Reminder(long guildId, long messageId, Instant at, String status) {
	}

	private final JdbcClient jdbc;
	private final EnrollmentService enrollments;
	private final DecisionQueries decisions;
	private final InboxService inbox;
	private final JournalReader journal;
	private final GuildService guilds;
	private final DmSender sender;
	private final boolean enabled;

	ReminderService(JdbcClient jdbc, EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox, JournalReader journal,
			GuildService guilds, DmSender sender, @Value("${attention.digest.enabled:true}") boolean enabled) {
		this.jdbc = jdbc;
		this.enrollments = enrollments;
		this.decisions = decisions;
		this.inbox = inbox;
		this.journal = journal;
		this.guilds = guilds;
		this.sender = sender;
		this.enabled = enabled;
	}

	/** One reminder per member and message; setting it again moves it. @return when it's due */
	@Transactional
	public Instant set(long userId, long guildId, long messageId, LocalDateTime localTime) {
		Enrollment e = enrollments.requireEnrolled(guildId, userId);
		if (localTime == null) {
			throw new UserError("Pick a date and time.");
		}
		Instant at = localTime.atZone(ZoneId.of(e.timezone())).toInstant();
		Instant now = Instant.now();
		if (!at.isAfter(now)) {
			throw new UserError("Pick a time in the future.");
		}
		if (at.isAfter(now.plus(MAX_AHEAD))) {
			throw new UserError("Pick a time within the next 30 days.");
		}
		if (visible(userId, guildId, messageId).isEmpty()) {
			throw new UserError("That message isn't available to you.");
		}
		jdbc.sql("""
				insert into reminder (guild_id, user_id, message_id, remind_at) values (?, ?, ?, ?)
				on conflict (guild_id, user_id, message_id) do update set remind_at = excluded.remind_at, status = 'PENDING', reason = null""")
				.params(guildId, userId, messageId, java.sql.Timestamp.from(at)).update();
		return at;
	}

	@Transactional
	public boolean cancel(long userId, long guildId, long messageId) {
		return jdbc.sql("delete from reminder where guild_id = ? and user_id = ? and message_id = ? and status = 'PENDING'")
				.params(guildId, userId, messageId).update() > 0;
	}

	/** The member's pending reminders, soonest first. */
	public List<Reminder> pending(long userId) {
		return jdbc.sql("select guild_id, message_id, remind_at, status from reminder where user_id = ? and status = 'PENDING' order by remind_at")
				.param(userId).query((rs, i) -> new Reminder(rs.getLong(1), rs.getLong(2), rs.getTimestamp(3).toInstant(), rs.getString(4))).list();
	}

	@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
	void tick() {
		if (enabled) {
			runDue(Instant.now());
		}
	}

	/** Sends the reminders due at {@code now}. @return how many DMs were sent */
	public int runDue(Instant now) {
		record Due(long guildId, long userId, long messageId) {
		}
		List<Due> due = jdbc.sql("select guild_id, user_id, message_id from reminder where status = 'PENDING' and remind_at <= ? order by remind_at limit 200")
				.param(java.sql.Timestamp.from(now)).query((rs, i) -> new Due(rs.getLong(1), rs.getLong(2), rs.getLong(3))).list();
		int sent = 0;
		for (Due d : due) {
			try {
				sent += remind(d.guildId(), d.userId(), d.messageId(), now) ? 1 : 0;
			}
			catch (RuntimeException ex) {
				log.warn("Reminder for member {} in guild {} failed ({}); will retry next minute", d.userId(), d.guildId(), ex.toString());
			}
		}
		return sent;
	}

	private boolean remind(long guildId, long userId, long messageId, Instant now) {
		Optional<Enrollment> e = enrollments.find(guildId, userId).filter(x -> x.status() == Enrollment.Status.OPTED_IN);
		if (e.isEmpty()) {
			return finish(guildId, userId, messageId, "CANCELLED", "NOT_OPTED_IN");
		}
		if (guilds.activePolicy(guildId).filter(p -> p.intelligenceEnabled() && p.allowDm()).isEmpty()) {
			return finish(guildId, userId, messageId, "CANCELLED", "DM_NOT_ALLOWED");
		}
		Optional<InboxService.Item> item = visible(userId, guildId, messageId);
		Optional<JournaledMessage> current = journal.current(messageId);
		if (item.isEmpty() || current.isEmpty() || journal.isDeleted(messageId)) {
			return finish(guildId, userId, messageId, "CANCELLED", "NOT_AVAILABLE");
		}
		String text = current.get().text();
		if (text != null && FactExtractor.extract(text).cancelled()) {
			return finish(guildId, userId, messageId, "CANCELLED", "SOURCE_CANCELLED");
		}
		if (e.get().deliveryMode() == Enrollment.DeliveryMode.QUIET) {
			return finish(guildId, userId, messageId, "INBOX", "QUIET_MODE");          // it's in their inbox; no DM
		}
		if (QuietHours.inside(e.get().quietStart(), e.get().quietEnd(), e.get().timezone(), now)) {
			Instant end = QuietHours.endAfter(e.get().quietEnd(), e.get().timezone(), now);
			jdbc.sql("update reminder set remind_at = ? where guild_id = ? and user_id = ? and message_id = ?")
					.params(java.sql.Timestamp.from(end), guildId, userId, messageId).update();
			return false;
		}
		if (!e.get().dmAvailable()) {
			return finish(guildId, userId, messageId, "CANCELLED", "DM_CLOSED");
		}
		JournaledMessage m = current.get();
		String preview = text == null || text.isBlank() ? "(the message text is no longer stored)" : quote(text);
		String facts = text == null ? "" : FactExtractor.extract(text).line();
		String dm = "⏰ **Reminder you asked for** · " + guilds.name(guildId).orElse("your server") + "\n" + preview
				+ (facts.isEmpty() ? "" : "\n" + facts);
		DmSender.SendResult r = sender.send(userId, new DmSender.DmMessage(dm.length() > DmSender.MAX_CHARS ? dm.substring(0, DmSender.MAX_CHARS - 1) + "…" : dm,
				m.jumpUrl()));
		return switch (r) {
			case DmSender.SendResult.Sent s -> {
				finish(guildId, userId, messageId, "SENT", null);
				yield true;
			}
			case DmSender.SendResult.DmClosed c -> {
				enrollments.markDmUnavailable(guildId, userId);
				yield finish(guildId, userId, messageId, "CANCELLED", "DM_CLOSED");
			}
			case DmSender.SendResult.Fatal f -> finish(guildId, userId, messageId, "CANCELLED", f.error());
			default -> false;                                                              // retried next minute
		};
	}

	/** The member's newest decision about this message, if they can still open it. */
	private Optional<InboxService.Item> visible(long userId, long guildId, long messageId) {
		return decisions.latestFor(userId, messageId).filter(d -> d.guildId() == guildId).flatMap(inbox::visibleItem);
	}

	private boolean finish(long guildId, long userId, long messageId, String status, String reason) {
		jdbc.sql("update reminder set status = ?, reason = ? where guild_id = ? and user_id = ? and message_id = ?")
				.params(status, reason, guildId, userId, messageId).update();
		return false;
	}

	private static String quote(String s) {
		String one = s.length() <= 200 ? s : s.substring(0, 199).stripTrailing() + "…";
		return "> " + one.replace("@", "@\u200b").replace("[", "(").replace("]", ")").replace("\n", "\n> ");
	}

	/** V-PRIV-03: /attention forget removes the member's reminders in that server. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			jdbc.sql("delete from reminder where guild_id = ? and user_id = ?").params(e.guildId(), e.userId()).update();
		}
	}
}
