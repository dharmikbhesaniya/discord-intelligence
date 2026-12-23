package app.attention.delivery;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import app.attention.authorization.MemberAccess;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.JournalReader;
import app.attention.events.JournaledMessage;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sends queued DMs (blueprint §6.9, F4). Every send re-checks, at send time: source not deleted (V-DLV-02),
 * guild DMs allowed and member still opted in with DMs open (V-DLV-03), and the member can still view the
 * message (auth #2, V-AUTH-07). Rate limits: a global bucket and a per-member gap (V-DLV-06); a member's other
 * queued DMs in the same server are carried in the same DM instead of waiting a gap each (P59). Retries with
 * backoff and jitter, then dead-letter (V-DLV-07). Woken right after commit, with a 1 s safety poll.
 */
@Component
public class Dispatcher implements SmartLifecycle {

	private static final Logger log = LoggerFactory.getLogger(Dispatcher.class);
	static final Duration[] BACKOFF = { Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(15), Duration.ofSeconds(60) };
	/** P59: most other queued DMs carried in one DM (keeps it under Discord's 2,000 characters). */
	static final int MAX_COMBINED = 5;
	private static final String CLAIM_RETURNING = """
			returning o.delivery_id, o.decision_id, o.guild_id, o.user_id, o.attempts, o.kind,
			    (select event_id from decision d where d.decision_id = o.decision_id),
			    (select array_to_string(reason_codes, ',') from decision d where d.decision_id = o.decision_id),
			    (select components->>'event_type' from decision d where d.decision_id = o.decision_id),
			    coalesce((select c.state = 'RESOLVED' from decision d join event_cluster c on c.cluster_id = d.cluster_id
			              where d.decision_id = o.decision_id), false)""";
	private static final org.springframework.jdbc.core.RowMapper<Claim> CLAIM = (rs, i) -> new Claim(rs.getObject(1, UUID.class),
			rs.getObject(2, UUID.class), rs.getLong(3), rs.getLong(4), rs.getInt(5), rs.getObject(7, UUID.class),
			List.of(rs.getString(8).split(",")), rs.getString(9), rs.getString(6), rs.getBoolean(10));

	private final JdbcClient jdbc;
	private final JournalReader journal;
	private final GuildService guilds;
	private final EnrollmentService enrollments;
	private final MemberAccess access;
	private final DmSender sender;
	private final app.attention.events.ComponentSigner signer;
	private final DeliveryProperties props;
	private final MeterRegistry meters;
	private final Clock clock = Clock.systemUTC();
	private final Semaphore wake = new Semaphore(0);
	private final Map<Long, Instant> lastSentTo = new ConcurrentHashMap<>();
	private final TokenBucket global;
	private volatile boolean running;
	private Thread loop;

	private final app.attention.understanding.AiAssist ai;

	Dispatcher(JdbcClient jdbc, JournalReader journal, GuildService guilds, EnrollmentService enrollments, MemberAccess access,
			DmSender sender, app.attention.events.ComponentSigner signer, DeliveryProperties props, MeterRegistry meters,
			app.attention.understanding.AiAssist ai) {
		this.ai = ai;
		this.signer = signer;
		this.jdbc = jdbc;
		this.journal = journal;
		this.guilds = guilds;
		this.enrollments = enrollments;
		this.access = access;
		this.sender = sender;
		this.props = props;
		this.meters = meters;
		this.global = new TokenBucket(props.globalPerSecond());
	}

	void wake() {
		wake.release();
	}

	/** Forget per-member send times and refill the global bucket (tests; the limits are in memory). */
	public void clearRateLimits() {
		lastSentTo.clear();
		global.refill();
	}

	/**
	 * Processes every delivery that is ready now, up to {@code concurrency} at a time (claimed in priority order).
	 * Returns how many were handled (sent, cancelled, failed or rescheduled); returns after all of them finished.
	 */
	public int dispatchOnce() {
		int handled = 0;
		Semaphore slots = new Semaphore(Math.max(1, props.concurrency()));
		try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
			Optional<Claim> claim;
			while ((claim = claimNext()).isPresent()) {
				Claim c = claim.get();
				slots.acquireUninterruptibly();
				pool.submit(() -> {
					try {
						handle(c);
					}
					catch (RuntimeException e) {
						log.error("Delivery {} failed unexpectedly; retrying later", c.deliveryId(), e);
						reschedule(c, BACKOFF[0], true);
					}
					finally {
						slots.release();
					}
				});
				handled++;
			}
		}
		return handled;
	}

	record Claim(UUID deliveryId, UUID decisionId, long guildId, long userId, int attempts, UUID eventId, List<String> reasons,
			String eventType, String kind, boolean clusterResolved) {
	}

	private Optional<Claim> claimNext() {
		return jdbc.sql("""
				update delivery_outbox o set status = 'SENDING', attempts = attempts + 1
				where delivery_id = (select delivery_id from delivery_outbox
				                     where status = 'PENDING' and next_attempt_at <= now()
				                       and not exists (select 1 from delivery_outbox x            -- P59: the worker already sending to
				                                       where x.user_id = delivery_outbox.user_id    -- this member takes these along
				                                         and x.status = 'SENDING')
				                     order by priority, created_at limit 1 for update skip locked)
				""" + CLAIM_RETURNING).query(CLAIM).optional();
	}

	/** P59: the member's other queued DMs in this server, claimed (without counting an attempt) to ride along with {@code c}. */
	private List<Claim> claimCompanions(Claim c) {
		return jdbc.sql("""
				update delivery_outbox o set status = 'SENDING'
				where delivery_id in (select delivery_id from delivery_outbox
				                      where status = 'PENDING' and user_id = ? and guild_id = ? and delivery_id <> ?
				                      order by priority, created_at limit ? for update skip locked)
				""" + CLAIM_RETURNING).params(c.userId(), c.guildId(), c.deliveryId(), MAX_COMBINED).query(CLAIM).list();
	}

	/**
	 * Send-time checks (V-DLV-02, V-DEC-10, V-DLV-03, auth #2). Returns the message if the DM may go out; otherwise
	 * records why not and returns empty.
	 */
	private Optional<JournaledMessage> sendable(Claim c) {
		Optional<JournaledMessage> msg = journal.find(c.eventId());
		if (msg.isEmpty() || journal.isDeleted(msg.get().messageId())) {
			finish(c, "CANCELLED", "SOURCE_DELETED");
			return Optional.empty();
		}
		JournaledMessage m = msg.get();
		if (!journal.isCurrentRevision(m.messageId(), m.revision())) {
			finish(c, "CANCELLED", "SOURCE_SUPERSEDED");
			return Optional.empty();
		}
		// Check the live claim and cluster again: both can change while the writer is running.
		Optional<Boolean> resolved = jdbc.sql("""
				select coalesce(cl.state = 'RESOLVED', false)
				from delivery_outbox o join decision d using (decision_id)
				left join event_cluster cl on cl.cluster_id = d.cluster_id
				where o.delivery_id = ? and o.status = 'SENDING'""")
				.param(c.deliveryId()).query(Boolean.class).optional();
		if (resolved.isEmpty()) return Optional.empty();
		if (resolved.get() && !"UPDATE".equals(c.kind())) {
			finish(c, "CANCELLED", "RESOLVED_BEFORE_SEND");                  // V-DEC-10: don't alert about something already fixed
			return Optional.empty();
		}
		Optional<GuildPolicy> policy = guilds.activePolicy(c.guildId());
		if (policy.isEmpty() || !policy.get().intelligenceEnabled() || !policy.get().allowDm()) {
			finish(c, "CANCELLED", "DM_NOT_ALLOWED");
			return Optional.empty();
		}
		if (m.guildId() != c.guildId() || !policy.get().readsSource(m.channelId(),
				access.sourcePrivate(c.guildId(), m.channelId(), m.threadId()).orElse(true), m.origin())) {
			finish(c, "CANCELLED", "SOURCE_OUT_OF_SCOPE");
			return Optional.empty();
		}
		Optional<Enrollment> e = enrollments.find(c.guildId(), c.userId());
		if (e.isEmpty() || e.get().status() != Enrollment.Status.OPTED_IN) {
			finish(c, "CANCELLED", "NOT_OPTED_IN");
			return Optional.empty();
		}
		if (e.get().deliveryMode() == Enrollment.DeliveryMode.QUIET) {
			finish(c, "CANCELLED", "QUIET_MODE");
			return Optional.empty();
		}
		if (heldBackByMode(c, e.get().deliveryMode())) {
			// DEV-22: the member chose "digest only" or "important only" after this DM was queued. Their current choice wins:
			// the item moves to their digest (the same rule as the decision table), nothing is sent now.
			jdbc.sql("""
					update decision set outcome = 'DIGEST', reason_codes = array_append(reason_codes, 'DELIVERY_MODE_DEFERRED')
					where decision_id = ? and outcome = 'IMMEDIATE'""").param(c.decisionId()).update();
			finish(c, "CANCELLED", "MOVED_TO_DIGEST");
			return Optional.empty();
		}
		if (!e.get().dmAvailable()) {
			finish(c, "FAILED_DM_CLOSED", "DM_CLOSED_EARLIER");
			return Optional.empty();
		}
		if (access.ageRestricted(c.guildId(), m.channelId()).orElse(false) && !(policy.get().sources().ageRestricted() && e.get().ageRestrictedOptIn())) {
			finish(c, "CANCELLED", "AGE_RESTRICTED");                          // the member or the server turned it off since
			return Optional.empty();
		}
		if ("SHARED".equals(c.kind())) {
			// P64: no channel access by design; the admin's sharing rule and the member's role must still hold now.
			java.util.Set<Long> shared = guilds.shareRoles(c.guildId(), m.channelId());
			if (access.roleIds(c.guildId(), c.userId()).stream().noneMatch(shared::contains)) {
				finish(c, "CANCELLED", "SHARE_REVOKED");
				return Optional.empty();
			}
		}
		else if (!access.canView(c.guildId(), c.userId(), m.channelId(), m.threadId()).allowed()) {
			finish(c, "CANCELLED", "ACCESS_REVOKED");                          // auth #2
			return Optional.empty();
		}
		return msg;
	}

	/**
	 * DEV-22: would the member's current mode keep this DM back? Same rule as the decision table: "important only" lets
	 * critical and always-notify items through, "digest only" only critical ones (incident or security alert, urgency ≥ 0.9).
	 */
	private boolean heldBackByMode(Claim c, Enrollment.DeliveryMode mode) {
		if (mode != Enrollment.DeliveryMode.IMPORTANT_ONLY && mode != Enrollment.DeliveryMode.DIGEST_ONLY) {
			return false;
		}
		boolean critical = jdbc.sql("""
				select coalesce(components->>'event_type' in ('INCIDENT', 'SECURITY_ALERT') and (components->>'U')::float8 >= 0.9, false)
				from decision where decision_id = ?""").param(c.decisionId()).query(Boolean.class).optional().orElse(false);
		boolean forced = c.reasons().stream().anyMatch(r -> r.startsWith("ALWAYS_KEYWORD") || r.startsWith("CUSTOM_NOTIFY"));
		return mode == Enrollment.DeliveryMode.DIGEST_ONLY ? !critical : !(critical || forced);
	}

	private void handle(Claim c) {
		Optional<JournaledMessage> msg = sendable(c);
		if (msg.isEmpty()) {
			return;
		}
		JournaledMessage m = msg.get();
		// P68: one-line AI summary of a long message, before any rate-limit slot is held (cached per text, so a retry or the
		// next member reuses it). Never for shared alerts: those members can't open the message, so they get no text.
		String summary = "SHARED".equals(c.kind()) ? null : ai.summarize(c.guildId(), m.messageId(), m.text()).orElse(null);
		if (sendable(c).isEmpty()) return;
		Instant slot = reservePerUserSlot(c.userId());
		if (slot == null) {
			reschedule(c, Duration.ofSeconds(props.perUserSeconds()), false);
			return;
		}
		if (!global.tryTake()) {
			lastSentTo.remove(c.userId(), slot);                               // give the member's slot back
			reschedule(c, Duration.ofMillis(1000L / Math.max(1, props.globalPerSecond())), false);
			return;
		}
		// P59: the member's other queued DMs ride along instead of waiting one per gap each.
		List<Claim> claimed = new java.util.ArrayList<>();
		List<Claim> companions = new java.util.ArrayList<>();
		List<DmComposer.Item> items = new java.util.ArrayList<>();
		List<JournaledMessage> companionMessages = new java.util.ArrayList<>();
		DmSender.SendResult result;
		try {
			claimed.addAll(claimCompanions(c));
			for (Claim other : claimed) {
				Optional<JournaledMessage> om = sendable(other);
				if (om.isPresent()) {
					companions.add(other);
					companionMessages.add(om.get());
					boolean sharedItem = "SHARED".equals(other.kind());       // shared items never carry text or a link
					items.add(new DmComposer.Item(other.eventType(), om.get().channelId(), om.get().threadId(),
							sharedItem ? null : om.get().text(), sharedItem ? null : om.get().jumpUrl(), "UPDATE".equals(other.kind())));
				}
			}
			String guildName = guilds.name(c.guildId()).orElse("your server");
			// Recheck every included item after enrichment/claiming, immediately before composition.
			for (int i = companions.size() - 1; i >= 0; i--) {
				Optional<JournaledMessage> fresh = sendable(companions.get(i));
				if (fresh.isEmpty()) {
					companions.remove(i);
					companionMessages.remove(i);
					items.remove(i);
				}
				else {
					Claim other = companions.get(i);
					JournaledMessage current = fresh.get();
					boolean sharedItem = "SHARED".equals(other.kind());
					companionMessages.set(i, current);
					items.set(i, new DmComposer.Item(other.eventType(), current.channelId(), current.threadId(),
							sharedItem ? null : current.text(), sharedItem ? null : current.jumpUrl(), "UPDATE".equals(other.kind())));
				}
			}
			Optional<JournaledMessage> fresh = sendable(c);
			if (fresh.isEmpty()) {
				release(claimed);
				lastSentTo.remove(c.userId(), slot);
				return;
			}
			if (!java.util.Objects.equals(m.text(), fresh.get().text())) summary = null;
			m = fresh.get();
			boolean shared = "SHARED".equals(c.kind());
			String text = shared
					? DmComposer.composeShared(c.eventType(), guildName,
							access.channelName(c.guildId(), m.channelId()).orElse("a channel you can't open"), c.reasons())
					: DmComposer.compose(c.eventType(), guildName, m.channelId(), m.threadId(), m.text(), c.reasons(), m.jumpUrl(), summary);
			if ("UPDATE".equals(c.kind())) {
				text = "**Updated:** " + text;
			}
			DmComposer.Combined combined = DmComposer.combine(text, items);
			// DEV-20: items that didn't fit Discord's limit go back to the queue and leave with the member's next DM.
			if (combined.included() < companions.size()) {
				List<Claim> leftOver = new java.util.ArrayList<>(companions.subList(combined.included(), companions.size()));
				release(leftOver);
				claimed.removeAll(leftOver);
				companionMessages.subList(combined.included(), companions.size()).clear();
				companions.subList(combined.included(), companions.size()).clear();
			}
			result = sender.send(c.userId(), new DmSender.DmMessage(combined.text(), shared ? null : m.jumpUrl(), actions(c)));
		}
		catch (RuntimeException ex) {
			release(claimed);
			lastSentTo.remove(c.userId(), slot);
			throw ex;
		}
		if (!(result instanceof DmSender.SendResult.Sent)) {
			lastSentTo.remove(c.userId(), slot);                               // nothing was delivered; don't block retries
			release(claimed);                                                  // they go out on their own turn
		}
		switch (result) {
			case DmSender.SendResult.Sent s -> {
				jdbc.sql("update delivery_outbox set status = 'SENT', sent_at = now(), discord_message_id = ?, last_error = null where delivery_id = ?")
						.params(s.discordMessageId(), c.deliveryId()).update();
				meters.counter("attention.deliveries", "status", "SENT").increment();
				recordLatency(m);
				for (int i = 0; i < companions.size(); i++) {
					jdbc.sql("""
							update delivery_outbox set status = 'SENT', sent_at = now(), discord_message_id = ?, last_error = null,
							    combined_into = ? where delivery_id = ?""")
							.params(s.discordMessageId(), c.deliveryId(), companions.get(i).deliveryId()).update();
					meters.counter("attention.deliveries", "status", "SENT").increment();
					meters.counter("attention.deliveries.combined").increment();
					recordLatency(companionMessages.get(i));
				}
			}
			case DmSender.SendResult.DmClosed d -> {
				enrollments.markDmUnavailable(c.guildId(), c.userId());
				finish(c, "FAILED_DM_CLOSED", "CANNOT_SEND_TO_USER");
			}
			case DmSender.SendResult.Fatal f -> dead(c, f.error());
			case DmSender.SendResult.Retryable r -> {
				if (c.attempts() >= props.maxAttempts()) {
					dead(c, r.error());
				}
				else {
					jdbc.sql("update delivery_outbox set last_error = ? where delivery_id = ?").params(r.error(), c.deliveryId()).update();
					reschedule(c, BACKOFF[Math.min(c.attempts() - 1, BACKOFF.length - 1)], true);
				}
			}
		}
	}

	private void recordLatency(JournaledMessage m) {
		if (m.receivedAt() != null) {
			io.micrometer.core.instrument.Timer.builder("attention.delivery.latency")
					.description("Message received by the bot → DM accepted by Discord")
					.publishPercentileHistogram().register(meters)
					.record(Duration.between(m.receivedAt().toInstant(), clock.instant()));
		}
	}

	/** Claimed companions that didn't go out return to the queue unchanged (no attempt was counted for them). */
	private void release(List<Claim> companions) {
		for (Claim o : companions) {
			jdbc.sql("update delivery_outbox set status = 'PENDING' where delivery_id = ? and status = 'SENDING'").param(o.deliveryId()).update();
		}
	}

	/** V-DLV-06: at most one DM per member per {@code perUserSeconds}; reserved atomically so parallel sends can't race. */
	/** @return the reservation (to release it if nothing is sent), or null if the member's slot is taken */
	private Instant reservePerUserSlot(long userId) {
		Instant now = clock.instant();
		boolean[] ok = { false };
		lastSentTo.compute(userId, (u, last) -> {
			if (last != null && last.plusSeconds(props.perUserSeconds()).isAfter(now)) {
				return last;
			}
			ok[0] = true;
			return now;
		});
		return ok[0] ? now : null;
	}

	/** Feedback buttons; ids are signed so they only work for this member and this decision (V-DLV-08). */
	private List<DmSender.Action> actions(Claim c) {
		String id = c.decisionId().toString();
		return List.of(
				new DmSender.Action(FeedbackIds.of("useful", id, c.userId(), signer), "Useful"),
				new DmSender.Action(FeedbackIds.of("notuseful", id, c.userId(), signer), "Not useful"),
				new DmSender.Action(FeedbackIds.of("why", id, c.userId(), signer), "Why?"));
	}

	private void finish(Claim c, String status, String reason) {
		jdbc.sql("update delivery_outbox set status = ?, last_error = ? where delivery_id = ? and status = 'SENDING'").params(status, reason, c.deliveryId()).update();
		meters.counter("attention.deliveries", "status", status).increment();
	}

	private void reschedule(Claim c, Duration delay, boolean countAttempt) {
		long jitterMs = ThreadLocalRandom.current().nextLong(0, Math.max(1, delay.toMillis() / 4));
		jdbc.sql("""
				update delivery_outbox set status = 'PENDING', next_attempt_at = now() + make_interval(secs => ?),
				    attempts = attempts - ? where delivery_id = ? and status = 'SENDING'""")
				.params((delay.toMillis() + jitterMs) / 1000.0, countAttempt ? 0 : 1, c.deliveryId()).update();
	}

	private void dead(Claim c, String error) {
		finish(c, "DEAD", error);
		jdbc.sql("insert into dead_letter (stage, event_id, delivery_id, error_code, attempts) values ('DELIVERY', ?, ?, ?, ?)")
				.params(c.eventId(), c.deliveryId(), error, c.attempts()).update();
		log.warn("Delivery {} dead after {} attempt(s): {}", c.deliveryId(), c.attempts(), error);
	}

	// ------------------------------------------------------------------ lifecycle

	@Override
	public void start() {
		// After a crash mid-send a row can be stuck in SENDING; retry it (at-least-once: a DM may rarely repeat).
		jdbc.sql("update delivery_outbox set status = 'PENDING' where status = 'SENDING'").update();
		running = true;
		if (props.dispatcherEnabled()) {
			loop = Thread.ofVirtual().name("dm-dispatcher").start(this::run);
		}
	}

	private void run() {
		while (running) {
			try {
				wake.tryAcquire(1, TimeUnit.SECONDS);
				wake.drainPermits();
				dispatchOnce();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			catch (RuntimeException e) {
				log.error("Dispatcher iteration failed", e);
			}
		}
	}

	@Override
	public void stop() {
		running = false;
		if (loop != null) {
			loop.interrupt();
		}
	}

	@Override
	public boolean isRunning() {
		return running;
	}

	/** Simple token bucket refilled continuously. */
	static final class TokenBucket {
		private final double perSecond;
		private double tokens;
		private long lastNanos = System.nanoTime();

		TokenBucket(int perSecond) {
			this.perSecond = perSecond;
			this.tokens = perSecond;
		}

		synchronized void refill() {
			tokens = perSecond;
			lastNanos = System.nanoTime();
		}

		synchronized boolean tryTake() {
			long now = System.nanoTime();
			tokens = Math.min(perSecond, tokens + (now - lastNanos) / 1e9 * perSecond);
			lastNanos = now;
			if (tokens >= 1) {
				tokens -= 1;
				return true;
			}
			return false;
		}
	}
}
