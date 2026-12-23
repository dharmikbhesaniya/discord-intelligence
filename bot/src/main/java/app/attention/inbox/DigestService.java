package app.attention.inbox;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.delivery.DmSender;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import app.attention.understanding.AiAssist;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Daily digest (F9): once a day, at the member's chosen local time, one DM with their DIGEST items. Every
 * item is re-checked when the digest is built (auth #3); nothing due → no DM.
 */
@Service
public class DigestService {

	private static final Logger log = LoggerFactory.getLogger(DigestService.class);
	static final int MAX_LINES = 15;

	private final EnrollmentService enrollments;
	private final DecisionQueries decisions;
	private final InboxService inbox;
	private final GuildService guilds;
	private final DmSender sender;
	private final AiAssist ai;
	private final boolean enabled;

	DigestService(EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox, GuildService guilds, DmSender sender,
			AiAssist ai, @Value("${attention.digest.enabled:true}") boolean enabled) {
		this.ai = ai;
		this.enrollments = enrollments;
		this.decisions = decisions;
		this.inbox = inbox;
		this.guilds = guilds;
		this.sender = sender;
		this.enabled = enabled;
	}

	@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
	void tick() {
		if (enabled) {
			runDue(Instant.now());
		}
	}

	/** Sends every digest that is due at {@code now}. Returns how many DMs were sent. */
	public int runDue(Instant now) {
		int sent = 0;
		for (Enrollment e : enrollments.digestCandidates()) {
			ZonedDateTime local = now.atZone(ZoneId.of(e.timezone()));
			LocalDate today = local.toLocalDate();
			if (local.toLocalTime().isBefore(e.digestTime())
					|| enrollments.lastDigestOn(e.guildId(), e.userId()).filter(d -> !d.isBefore(today)).isPresent()) {
				continue;
			}
			try {
				sent += send(e, today) ? 1 : 0;
			}
			catch (RuntimeException ex) {
				// DEV-20: one member's problem doesn't stop the others' digests; theirs is tried again next minute.
				log.warn("Digest for member {} in guild {} failed ({}); will retry next minute", e.userId(), e.guildId(), ex.toString());
			}
		}
		return sent;
	}

	private boolean send(Enrollment e, LocalDate today) {
		var policy = guilds.activePolicy(e.guildId()).filter(p -> p.intelligenceEnabled() && p.allowDm());
		if (policy.isEmpty()) return false;
		List<DecisionView> due = decisions.pendingDigest(e.guildId(), e.userId());
		List<UUID> handled = new ArrayList<>();
		record Prepared(String original, String summary) {}
		var prepared = new java.util.HashMap<UUID, Prepared>();
		for (DecisionView d : due) {
			handled.add(d.decisionId());
			if (prepared.size() < MAX_LINES) inbox.currentDeliveryItem(d, policy.get()).ifPresent(item ->
					prepared.put(d.decisionId(), new Prepared(item.message().text(),
							ai.summarize(e.guildId(), item.message().messageId(), item.message().text()).orElse(null))));
		}
		// Re-read consent, policy and pending decisions after the last potentially slow AI call.
		var current = enrollments.find(e.guildId(), e.userId())
				.filter(x -> x.status() == Enrollment.Status.OPTED_IN && x.deliveryMode() != Enrollment.DeliveryMode.QUIET);
		var currentPolicy = guilds.activePolicy(e.guildId()).filter(p -> p.intelligenceEnabled() && p.allowDm());
		if (current.isEmpty() || currentPolicy.isEmpty()
				|| !current.get().timezone().equals(e.timezone()) || !current.get().digestTime().equals(e.digestTime())) return false;
		List<String> lines = new ArrayList<>();
		var stillPending = decisions.pendingDigest(e.guildId(), e.userId()).stream()
				.filter(d -> handled.contains(d.decisionId())).toList();
		for (DecisionView d : stillPending) {
			inbox.currentDeliveryItem(d, currentPolicy.get()).ifPresent(item -> {
				Prepared prior = prepared.get(d.decisionId());
				String summary = prior != null && java.util.Objects.equals(prior.original(), item.message().text())
						? prior.summary() : null;
				lines.add(InboxService.line(item, summary));
			});
		}
		if (lines.isEmpty() || !current.get().dmAvailable()) {
			decisions.markDigested(handled);
			enrollments.markDigestSent(e.guildId(), e.userId(), today);
			return false;
		}
		String guild = guilds.name(e.guildId()).orElse("your server");
		String text = compose(guild, lines);
		String jump = "https://discord.com/channels/" + e.guildId();
		DmSender.SendResult r = sender.send(e.userId(), new DmSender.DmMessage(text, jump));
		switch (r) {
			case DmSender.SendResult.Sent s -> {
				decisions.markDigested(handled);
				enrollments.markDigestSent(e.guildId(), e.userId(), today);
				return true;
			}
			case DmSender.SendResult.DmClosed c -> {
				enrollments.markDmUnavailable(e.guildId(), e.userId());
				enrollments.markDigestSent(e.guildId(), e.userId(), today);
				return false;
			}
			case DmSender.SendResult.Fatal f -> {
				// The same digest would fail again; today's is skipped and the items stay in the inbox (and the next digest).
				log.warn("Digest for member {} in guild {} can't be sent ({}); skipped today", e.userId(), e.guildId(), f.error());
				enrollments.markDigestSent(e.guildId(), e.userId(), today);
				return false;
			}
			default -> {
				log.warn("Digest for member {} in guild {} not sent ({}); will retry next minute", e.userId(), e.guildId(), r);
				return false;
			}
		}
	}

	/**
	 * DEV-20: one Discord message: up to {@link #MAX_LINES} lines, as many as fit 2,000 characters; the rest are counted
	 * ("…and N more") and wait in the inbox.
	 */
	static String compose(String guild, List<String> lines) {
		StringBuilder text = new StringBuilder("**Your daily digest · %s** (%d)".formatted(guild, lines.size()));
		int shown = 0;
		for (String l : lines) {
			String more = moreLine(lines.size() - shown - 1);
			if (shown == MAX_LINES || text.length() + 1 + l.length() + (shown + 1 < lines.size() ? 1 + more.length() : 0) > DmSender.MAX_CHARS) {
				break;
			}
			text.append('\n').append(l);
			shown++;
		}
		if (shown < lines.size()) {
			text.append('\n').append(moreLine(lines.size() - shown));
		}
		return text.length() <= DmSender.MAX_CHARS ? text.toString() : text.substring(0, DmSender.MAX_CHARS - 1) + "…";
	}

	private static String moreLine(int n) {
		return "…and " + n + " more in `/attention inbox`";
	}
}
