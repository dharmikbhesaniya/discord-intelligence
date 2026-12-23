package app.attention.inbox;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
	private final app.attention.enrollment.MemberPreferences preferences;
	private final boolean enabled;

	DigestService(EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox, GuildService guilds, DmSender sender,
			AiAssist ai, app.attention.enrollment.MemberPreferences preferences, @Value("${attention.digest.enabled:true}") boolean enabled) {
		this.preferences = preferences;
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
		java.util.Set<Long> combining = preferences.combiningDigests();
		java.util.Map<Long, List<Enrollment>> byMember = new java.util.LinkedHashMap<>();
		for (Enrollment e : enrollments.digestCandidates()) {
			byMember.computeIfAbsent(e.userId(), u -> new ArrayList<>()).add(e);
		}
		for (List<Enrollment> theirs : byMember.values()) {
			long user = theirs.getFirst().userId();
			try {
				if (combining.contains(user) && theirs.size() > 1) {
					// DEV-25: one DM at the earliest of their digest times, covering every server not done today.
					List<Enrollment> open = theirs.stream().filter(e -> !doneToday(e, now)).toList();
					if (open.stream().anyMatch(e -> due(e, now))) {
						sent += sendCombined(open, now) ? 1 : 0;
					}
					continue;
				}
			}
			catch (RuntimeException ex) {
				log.warn("Combined digest for member {} failed ({}); will retry next minute", user, ex.toString());
				continue;
			}
			for (Enrollment e : theirs) {
				if (!due(e, now) || doneToday(e, now)) {
					continue;
				}
				try {
					sent += send(e, today(e, now)) ? 1 : 0;
				}
				catch (RuntimeException ex) {
					// DEV-20: one member's problem doesn't stop the others' digests; theirs is tried again next minute.
					log.warn("Digest for member {} in guild {} failed ({}); will retry next minute", e.userId(), e.guildId(), ex.toString());
				}
			}
		}
		return sent;
	}

	private static LocalDate today(Enrollment e, Instant now) {
		return now.atZone(ZoneId.of(e.timezone())).toLocalDate();
	}

	private static boolean due(Enrollment e, Instant now) {
		return !now.atZone(ZoneId.of(e.timezone())).toLocalTime().isBefore(e.digestTime());
	}

	private boolean doneToday(Enrollment e, Instant now) {
		LocalDate today = today(e, now);
		return enrollments.lastDigestOn(e.guildId(), e.userId()).filter(d -> !d.isBefore(today)).isPresent();
	}

	/**
	 * One server's digest, checked and ready (auth #3): {@code lines} empty means there's nothing to send (done for today);
	 * null means "not now" (DMs not allowed, or the settings changed meanwhile).
	 */
	private record Section(Enrollment e, LocalDate today, String guild, List<String> lines, List<UUID> handled, boolean dmAvailable) {
	}

	private Section prepare(Enrollment e, LocalDate today) {
		var policy = guilds.activePolicy(e.guildId()).filter(p -> p.intelligenceEnabled() && p.allowDm());
		if (policy.isEmpty()) return null;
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
				|| !current.get().timezone().equals(e.timezone()) || !current.get().digestTime().equals(e.digestTime())) return null;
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
		return new Section(e, today, guilds.name(e.guildId()).orElse("your server"), lines, handled, current.get().dmAvailable());
	}

	private void done(Section s) {
		decisions.markDigested(s.handled());
		enrollments.markDigestSent(s.e().guildId(), s.e().userId(), s.today());
	}

	private boolean send(Enrollment e, LocalDate today) {
		Section s = prepare(e, today);
		if (s == null) return false;
		if (s.lines().isEmpty() || !s.dmAvailable()) {
			done(s);
			return false;
		}
		return deliver(List.of(s), compose(s.guild(), s.lines()), "https://discord.com/channels/" + e.guildId());
	}

	/** DEV-25: the member's servers in one DM, each under its own heading; each server's checks as for its own digest. */
	private boolean sendCombined(List<Enrollment> theirs, Instant now) {
		List<Section> sending = new ArrayList<>();
		for (Enrollment e : theirs) {
			Section s = prepare(e, today(e, now));
			if (s == null) continue;
			if (s.lines().isEmpty() || !s.dmAvailable()) {
				done(s);
			}
			else {
				sending.add(s);
			}
		}
		if (sending.isEmpty()) return false;
		if (sending.size() == 1) {
			Section only = sending.getFirst();
			return deliver(sending, compose(only.guild(), only.lines()), "https://discord.com/channels/" + only.e().guildId());
		}
		return deliver(sending, composeCombined(sending.stream().map(s -> java.util.Map.entry(s.guild(), s.lines())).toList()),
				"https://discord.com/channels/@me");
	}

	private boolean deliver(List<Section> sections, String text, String jump) {
		Enrollment first = sections.getFirst().e();
		DmSender.SendResult r = sender.send(first.userId(), new DmSender.DmMessage(text, jump));
		switch (r) {
			case DmSender.SendResult.Sent sent -> {
				sections.forEach(this::done);
				return true;
			}
			case DmSender.SendResult.DmClosed c -> {
				sections.forEach(s -> {
					enrollments.markDmUnavailable(s.e().guildId(), s.e().userId());
					enrollments.markDigestSent(s.e().guildId(), s.e().userId(), s.today());
				});
				return false;
			}
			case DmSender.SendResult.Fatal f -> {
				// The same digest would fail again; today's is skipped and the items stay in the inbox (and the next digest).
				log.warn("Digest for member {} can't be sent ({}); skipped today", first.userId(), f.error());
				sections.forEach(s -> enrollments.markDigestSent(s.e().guildId(), s.e().userId(), s.today()));
				return false;
			}
			default -> {
				log.warn("Digest for member {} not sent ({}); will retry next minute", first.userId(), r);
				return false;
			}
		}
	}

	/**
	 * DEV-25: one Discord message for several servers: a heading per server, then as many lines (up to {@link #MAX_LINES}
	 * in all) as fit 2,000 characters; the rest are counted and wait in each server's inbox.
	 */
	static String composeCombined(List<java.util.Map.Entry<String, List<String>>> servers) {
		int total = servers.stream().mapToInt(s -> s.getValue().size()).sum();
		String footerMax = "…and " + total + " more in the web inbox (All servers)";
		StringBuilder text = new StringBuilder("**Your daily digest** (%d servers, %d items)".formatted(servers.size(), total));
		int shown = 0;
		for (var server : servers) {
			String heading = "\n\n**" + server.getKey() + "** (" + server.getValue().size() + ")";
			if (text.length() + heading.length() + 1 + footerMax.length() > DmSender.MAX_CHARS) {
				break;
			}
			text.append(heading);
			for (String l : server.getValue()) {
				if (shown == MAX_LINES || text.length() + 1 + l.length() + 1 + footerMax.length() > DmSender.MAX_CHARS) {
					break;
				}
				text.append('\n').append(l);
				shown++;
			}
		}
		if (shown < total) {
			text.append("\n…and ").append(total - shown).append(" more in the web inbox (All servers)");
		}
		return text.length() <= DmSender.MAX_CHARS ? text.toString() : text.substring(0, DmSender.MAX_CHARS - 1) + "…";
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
