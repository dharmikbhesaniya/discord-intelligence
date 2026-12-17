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
			sent += send(e, today) ? 1 : 0;
		}
		return sent;
	}

	private boolean send(Enrollment e, LocalDate today) {
		List<DecisionView> due = decisions.pendingDigest(e.guildId(), e.userId());
		List<UUID> handled = new ArrayList<>();
		List<String> lines = new ArrayList<>();
		for (DecisionView d : due) {
			handled.add(d.decisionId());                                     // hidden items are dropped, not retried
			// P68: long messages get a one-line AI summary (only the lines that will be shown)
			inbox.visibleItem(d).ifPresent(item -> lines.add(InboxService.line(item,
					lines.size() < MAX_LINES ? ai.summarize(e.guildId(), item.message().text()).orElse(null) : null)));
		}
		if (lines.isEmpty() || !e.dmAvailable()) {
			decisions.markDigested(handled);
			enrollments.markDigestSent(e.guildId(), e.userId(), today);
			return false;
		}
		String guild = guilds.name(e.guildId()).orElse("your server");
		StringBuilder text = new StringBuilder("**Your daily digest · %s** (%d)\n".formatted(guild, lines.size()));
		lines.stream().limit(MAX_LINES).forEach(l -> text.append(l).append('\n'));
		if (lines.size() > MAX_LINES) {
			text.append("…and ").append(lines.size() - MAX_LINES).append(" more in `/attention inbox`\n");
		}
		String jump = "https://discord.com/channels/" + e.guildId();
		DmSender.SendResult r = sender.send(e.userId(), new DmSender.DmMessage(text.toString().strip(), jump));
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
			default -> {
				log.warn("Digest for member {} in guild {} not sent ({}); will retry next minute", e.userId(), e.guildId(), r);
				return false;
			}
		}
	}
}
