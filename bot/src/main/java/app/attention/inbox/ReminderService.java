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
import org.springframework.data.domain.PageRequest;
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
	/** Most due reminders handled in one tick; the rest wait for the next minute. */
	static final int DUE_BATCH = 200;
	/** Longest message text quoted in a reminder DM. */
	static final int PREVIEW_CHARS = 200;
	static final String PENDING = "PENDING";

	/** @param at when it's due, in the member's time zone for that server */
	public record Reminder(long guildId, long messageId, Instant at, String status) {
	}

	private final ReminderRepository repo;
	private final EnrollmentService enrollments;
	private final DecisionQueries decisions;
	private final InboxService inbox;
	private final JournalReader journal;
	private final GuildService guilds;
	private final DmSender sender;
	private final boolean enabled;

	ReminderService(ReminderRepository repo, EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox, JournalReader journal,
			GuildService guilds, DmSender sender, @Value("${attention.digest.enabled:true}") boolean enabled) {
		this.repo = repo;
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
		repo.upsertPending(guildId, userId, messageId, at);
		return at;
	}

	@Transactional
	public boolean cancel(long userId, long guildId, long messageId) {
		return repo.deletePending(guildId, userId, messageId) > 0;
	}

	/** The member's pending reminders, soonest first. */
	public List<Reminder> pending(long userId) {
		return repo.findByUserIdAndStatusOrderByRemindAt(userId, PENDING).stream().map(ReminderEntity::toReminder).toList();
	}

	@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
	void tick() {
		if (enabled) {
			runDue(Instant.now());
		}
	}

	/** Sends the reminders due at {@code now}. @return how many DMs were sent */
	public int runDue(Instant now) {
		List<ReminderEntity> due = repo.due(now, PageRequest.of(0, DUE_BATCH));
		int sent = 0;
		for (ReminderEntity d : due) {
			try {
				sent += remind(d.getGuildId(), d.getUserId(), d.getMessageId(), now) ? 1 : 0;
			}
			catch (RuntimeException ex) {
				log.warn("Reminder for member {} in guild {} failed ({}); will retry next minute", d.getUserId(), d.getGuildId(), ex.toString());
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
			repo.moveTo(guildId, userId, messageId, end);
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
		repo.finish(guildId, userId, messageId, status, reason);
		return false;
	}

	private static String quote(String s) {
		String one = s.length() <= PREVIEW_CHARS ? s : s.substring(0, PREVIEW_CHARS - 1).stripTrailing() + "…";
		return app.attention.text.SafeText.quote(app.attention.text.SafeText.inline(one));
	}

	/** V-PRIV-03: /attention forget removes the member's reminders in that server. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			repo.deleteMember(e.guildId(), e.userId());
		}
	}
}
