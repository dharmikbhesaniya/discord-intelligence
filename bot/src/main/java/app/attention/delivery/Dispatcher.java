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
 * message (auth #2, V-AUTH-07). Rate limits: a global bucket and a per-member gap (V-DLV-06). Retries with
 * backoff and jitter, then dead-letter (V-DLV-07). Woken right after commit, with a 1 s safety poll.
 */
@Component
public class Dispatcher implements SmartLifecycle {

	private static final Logger log = LoggerFactory.getLogger(Dispatcher.class);
	static final Duration[] BACKOFF = { Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(15), Duration.ofSeconds(60) };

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

	Dispatcher(JdbcClient jdbc, JournalReader journal, GuildService guilds, EnrollmentService enrollments, MemberAccess access,
			DmSender sender, app.attention.events.ComponentSigner signer, DeliveryProperties props, MeterRegistry meters) {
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

	/** Processes every delivery that is ready now. Returns how many were handled (sent, cancelled, failed or rescheduled). */
	public int dispatchOnce() {
		int handled = 0;
		Optional<Claim> claim;
		while ((claim = claimNext()).isPresent()) {
			handle(claim.get());
			handled++;
		}
		return handled;
	}

	record Claim(UUID deliveryId, UUID decisionId, long guildId, long userId, int attempts, UUID eventId, List<String> reasons,
			String eventType, String kind) {
	}

	private Optional<Claim> claimNext() {
		return jdbc.sql("""
				update delivery_outbox o set status = 'SENDING', attempts = attempts + 1
				where delivery_id = (select delivery_id from delivery_outbox
				                     where status = 'PENDING' and next_attempt_at <= now()
				                     order by priority, created_at limit 1 for update skip locked)
				returning o.delivery_id, o.decision_id, o.guild_id, o.user_id, o.attempts, o.kind,
				    (select event_id from decision d where d.decision_id = o.decision_id),
				    (select array_to_string(reason_codes, ',') from decision d where d.decision_id = o.decision_id),
				    (select components->>'event_type' from decision d where d.decision_id = o.decision_id)""")
				.query((rs, i) -> new Claim(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3), rs.getLong(4),
						rs.getInt(5), rs.getObject(7, UUID.class), List.of(rs.getString(8).split(",")), rs.getString(9), rs.getString(6)))
				.optional();
	}

	private void handle(Claim c) {
		Optional<JournaledMessage> msg = journal.find(c.eventId());
		if (msg.isEmpty() || journal.isDeleted(msg.get().messageId())) {
			finish(c, "CANCELLED", "SOURCE_DELETED");
			return;
		}
		JournaledMessage m = msg.get();
		Optional<GuildPolicy> policy = guilds.activePolicy(c.guildId());
		if (policy.isEmpty() || !policy.get().intelligenceEnabled() || !policy.get().allowDm()) {
			finish(c, "CANCELLED", "DM_NOT_ALLOWED");
			return;
		}
		Optional<Enrollment> e = enrollments.find(c.guildId(), c.userId());
		if (e.isEmpty() || e.get().status() != Enrollment.Status.OPTED_IN) {
			finish(c, "CANCELLED", "NOT_OPTED_IN");
			return;
		}
		if (!e.get().dmAvailable()) {
			finish(c, "FAILED_DM_CLOSED", "DM_CLOSED_EARLIER");
			return;
		}
		if (!access.canView(c.guildId(), c.userId(), m.channelId(), m.threadId()).allowed()) {
			finish(c, "CANCELLED", "ACCESS_REVOKED");                          // auth #2
			return;
		}
		Instant now = clock.instant();
		Instant last = lastSentTo.get(c.userId());
		if ((last != null && last.plusSeconds(props.perUserSeconds()).isAfter(now)) || !global.tryTake()) {
			reschedule(c, Duration.ofSeconds(props.perUserSeconds()), false);
			return;
		}
		String guildName = guilds.name(c.guildId()).orElse("your server");
		String text = DmComposer.compose(c.eventType(), guildName, m.channelId(), m.threadId(), m.text(), c.reasons());
		if ("UPDATE".equals(c.kind())) {
			text = "**Updated:** " + text;
		}
		DmSender.SendResult result = sender.send(c.userId(), new DmSender.DmMessage(text, m.jumpUrl(), actions(c)));
		switch (result) {
			case DmSender.SendResult.Sent s -> {
				lastSentTo.put(c.userId(), clock.instant());
				jdbc.sql("update delivery_outbox set status = 'SENT', sent_at = now(), discord_message_id = ?, last_error = null where delivery_id = ?")
						.params(s.discordMessageId(), c.deliveryId()).update();
				meters.counter("attention.deliveries", "status", "SENT").increment();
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

	/** Feedback buttons; ids are signed so they only work for this member and this decision (V-DLV-08). */
	private List<DmSender.Action> actions(Claim c) {
		String id = c.decisionId().toString();
		return List.of(
				new DmSender.Action(FeedbackIds.of("useful", id, c.userId(), signer), "Useful"),
				new DmSender.Action(FeedbackIds.of("notuseful", id, c.userId(), signer), "Not useful"),
				new DmSender.Action(FeedbackIds.of("why", id, c.userId(), signer), "Why?"));
	}

	private void finish(Claim c, String status, String reason) {
		jdbc.sql("update delivery_outbox set status = ?, last_error = ? where delivery_id = ?").params(status, reason, c.deliveryId()).update();
		meters.counter("attention.deliveries", "status", status).increment();
	}

	private void reschedule(Claim c, Duration delay, boolean countAttempt) {
		long jitterMs = ThreadLocalRandom.current().nextLong(0, Math.max(1, delay.toMillis() / 4));
		jdbc.sql("""
				update delivery_outbox set status = 'PENDING', next_attempt_at = now() + make_interval(secs => ?),
				    attempts = attempts - ? where delivery_id = ?""")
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
