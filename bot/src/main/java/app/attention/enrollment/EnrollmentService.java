package app.attention.enrollment;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.time.LocalTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import app.attention.profile.ProfileService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in, pause, resume, forget and delivery settings (F3, F11, F12; V-ENR-01..03, V-PRIV-03). */
@Service
public class EnrollmentService implements OptedInCounter {

	/** Bump when the consent text changes; members are asked again (V-ENR-03). */
	public static final int CONSENT_VERSION = 1;

	private final JdbcClient jdbc;
	private final GuildService guilds;
	private final ProfileService profiles;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;

	EnrollmentService(JdbcClient jdbc, GuildService guilds, ProfileService profiles, AuditLog audit, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.guilds = guilds;
		this.profiles = profiles;
		this.audit = audit;
		this.events = events;
	}

	public Optional<Enrollment> find(long guildId, long userId) {
		return jdbc.sql("select * from member_enrollment where guild_id = ? and user_id = ?")
				.params(guildId, userId).query(EnrollmentService::map).optional();
	}

	/** The member must be opted in (or paused) with the current consent to change their profile. */
	public Enrollment requireEnrolled(long guildId, long userId) {
		Enrollment e = find(guildId, userId).filter(x -> x.status() != Enrollment.Status.LEFT)
				.orElseThrow(() -> new UserError("You haven't opted in yet. Run `/attention setup` first."));
		if (e.consentVersion() < CONSENT_VERSION) {
			throw new UserError("Our privacy notice changed. Please run `/attention setup` again to continue.");
		}
		return e;
	}

	/**
	 * F3: opt in with initial topics and event types. Safe to repeat (re-running setup updates choices).
	 * V-ENR-01 guild enabled, V-ENR-02 humans only, V-ENR-03 consent recorded.
	 */
	@Transactional
	public Enrollment optIn(long guildId, long userId, boolean isBot, Set<String> topics, Set<String> eventTypes,
			Enrollment.DeliveryMode mode) {
		if (isBot) {
			throw new UserError("Bots can't opt in.");
		}
		if (!guilds.isEnabled(guildId)) {
			throw new UserError("An admin hasn't turned the bot on in this server yet (they can use `/admin setup`).");
		}
		if (topics.isEmpty()) {
			throw new UserError("Pick at least one topic so I know what matters to you.");
		}
		jdbc.sql("""
				insert into member_enrollment (guild_id, user_id, status, consent_version, delivery_mode)
				values (?, ?, 'OPTED_IN', ?, ?)
				on conflict (guild_id, user_id) do update set status = 'OPTED_IN', consent_version = excluded.consent_version,
				    delivery_mode = excluded.delivery_mode, dm_available = true, updated_at = now()""")
				.params(guildId, userId, CONSENT_VERSION, mode.name()).update();
		profiles.setTopics(guildId, userId, topics, profiles.profile(guildId, userId).mutedTopics());
		profiles.setEventTypes(guildId, userId, eventTypes);
		audit.record(guildId, userId, "MEMBER_OPTED_IN", Map.of("consent_version", CONSENT_VERSION));
		events.publishEvent(new EnrollmentChanged(guildId, userId, Enrollment.Status.OPTED_IN));
		return find(guildId, userId).orElseThrow();
	}

	@Transactional
	public void pause(long guildId, long userId) {
		requireEnrolled(guildId, userId);
		setStatus(guildId, userId, "PAUSED", "MEMBER_PAUSED");
	}

	@Transactional
	public void resume(long guildId, long userId) {
		requireEnrolled(guildId, userId);
		setStatus(guildId, userId, "OPTED_IN", "MEMBER_RESUMED");
		// P70: resuming is how a member says "try DMs again" after turning them back on in Discord.
		jdbc.sql("update member_enrollment set dm_available = true where guild_id = ? and user_id = ?").params(guildId, userId).update();
	}

	/** Member left the server: stop processing for them; data kept until retention or /attention forget. */
	@Transactional
	public void memberLeft(long guildId, long userId) {
		int n = jdbc.sql("update member_enrollment set status = 'LEFT', updated_at = now() where guild_id = ? and user_id = ? and status <> 'LEFT'")
				.params(guildId, userId).update();
		if (n > 0) {
			audit.record(guildId, userId, "MEMBER_LEFT", Map.of());
			events.publishEvent(new EnrollmentChanged(guildId, userId, Enrollment.Status.LEFT));
		}
	}

	/** F12 / V-PRIV-03: delete everything about this member in this server. The audit row holds counts only. */
	@Transactional
	public int forget(long guildId, long userId) {
		int rules = profiles.deleteAll(guildId, userId);
		int enrollment = jdbc.sql("delete from member_enrollment where guild_id = ? and user_id = ?").params(guildId, userId).update();
		audit.record(guildId, userId, "MEMBER_FORGOTTEN", Map.of("rules_deleted", rules, "enrollment_deleted", enrollment));
		events.publishEvent(new EnrollmentChanged(guildId, userId, null));
		return rules + enrollment;
	}

	@Transactional
	public void setDeliveryMode(long guildId, long userId, Enrollment.DeliveryMode mode) {
		requireEnrolled(guildId, userId);
		jdbc.sql("update member_enrollment set delivery_mode = ?, updated_at = now() where guild_id = ? and user_id = ?")
				.params(mode.name(), guildId, userId).update();
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("delivery_mode", mode.name()));
	}

	/** Parses and saves digest time, quiet hours ("23:00-08:00" or empty), time zone and hourly cap (V-CFG-03). */
	@Transactional
	public void setSchedule(long guildId, long userId, String digest, String quiet, String timezone, String cap) {
		setSchedule(guildId, userId, Schedule.parse(digest, quiet, timezone, cap));
	}

	@Transactional
	void setSchedule(long guildId, long userId, Schedule s) {
		requireEnrolled(guildId, userId);
		jdbc.sql("""
				update member_enrollment set digest_time = ?, quiet_start = ?, quiet_end = ?, timezone = ?,
				    max_immediate_per_hour = ?, updated_at = now() where guild_id = ? and user_id = ?""")
				.params(Time.valueOf(s.digestTime()), s.quietStart() == null ? null : Time.valueOf(s.quietStart()),
						s.quietEnd() == null ? null : Time.valueOf(s.quietEnd()), s.timezone(), s.hourlyCap(), guildId, userId)
				.update();
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("schedule", true));
	}

	/** V-DLV-04: Discord refused a DM (privacy settings); stop trying until the member resumes or opts in again (P70). */
	@Transactional
	public void markDmUnavailable(long guildId, long userId) {
		jdbc.sql("update member_enrollment set dm_available = false, updated_at = now() where guild_id = ? and user_id = ?")
				.params(guildId, userId).update();
	}

	/** DEV-25: every server this member has settings in (any status), oldest first. */
	public java.util.List<Enrollment> allFor(long userId) {
		return jdbc.sql("select * from member_enrollment where user_id = ? order by guild_id").param(userId)
				.query(EnrollmentService::map).list();
	}

	/** Opted-in members in active servers who get digests (not QUIET). The caller checks each member's local date. */
	public java.util.List<Enrollment> digestCandidates() {
		return jdbc.sql("""
				select e.* from member_enrollment e join guild g using (guild_id)
				where e.status = 'OPTED_IN' and e.delivery_mode <> 'QUIET' and g.status = 'ACTIVE'""")
				.query(EnrollmentService::map).list();
	}

	public java.util.Optional<java.time.LocalDate> lastDigestOn(long guildId, long userId) {
		return jdbc.sql("select last_digest_on from member_enrollment where guild_id = ? and user_id = ?").params(guildId, userId)
				.query((rs, i) -> rs.getDate(1) == null ? null : rs.getDate(1).toLocalDate()).optional();
	}

	public void markDigestSent(long guildId, long userId, java.time.LocalDate localDate) {
		jdbc.sql("update member_enrollment set last_digest_on = ? where guild_id = ? and user_id = ?")
				.params(java.sql.Date.valueOf(localDate), guildId, userId).update();
	}

	/** Feedback suggestion: lower the hourly limit (V-FB-03, applied only on [Apply]). */
	/**
	 * When the member is @mentioned, Discord already pings them. True (the default): the bot doesn't send a second DM about
	 * it. False: the bot DMs them too (its usual rules still decide).
	 */
	@Transactional
	public void setSkipNativePings(long guildId, long userId, boolean skip) {
		requireEnrolled(guildId, userId);
		jdbc.sql("update member_enrollment set skip_native_pings = ?, updated_at = now() where guild_id = ? and user_id = ?")
				.params(skip, guildId, userId).update();
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("skip_native_pings", skip));
	}

	/** Hear about age-restricted (NSFW) channels this member can view, where the server allows them. Off by default. */
	@Transactional
	public void setAgeRestrictedOptIn(long guildId, long userId, boolean optIn) {
		requireEnrolled(guildId, userId);
		jdbc.sql("update member_enrollment set age_restricted_opt_in = ?, updated_at = now() where guild_id = ? and user_id = ?")
				.params(optIn, guildId, userId).update();
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("age_restricted_opt_in", optIn));
	}

	/** Members of this server who turned age-restricted channels on. */
	public Set<Long> ageRestrictedOptIns(long guildId) {
		return new java.util.HashSet<>(jdbc.sql("select user_id from member_enrollment where guild_id = ? and age_restricted_opt_in")
				.param(guildId).query(Long.class).list());
	}

	@Transactional
	public void setHourlyCap(long guildId, long userId, int cap) {
		requireEnrolled(guildId, userId);
		jdbc.sql("update member_enrollment set max_immediate_per_hour = ?, updated_at = now() where guild_id = ? and user_id = ?")
				.params(Math.max(1, Math.min(30, cap)), guildId, userId).update();
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("hourly_cap", cap, "source", "feedback"));
	}

	@Override
	public long countOptedIn(long guildId) {
		return jdbc.sql("select count(*) from member_enrollment where guild_id = ? and status = 'OPTED_IN'")
				.param(guildId).query(Long.class).single();
	}

	private void setStatus(long guildId, long userId, String status, String action) {
		jdbc.sql("update member_enrollment set status = ?, updated_at = now() where guild_id = ? and user_id = ?")
				.params(status, guildId, userId).update();
		audit.record(guildId, userId, action, Map.of());
		events.publishEvent(new EnrollmentChanged(guildId, userId, Enrollment.Status.valueOf(status)));
	}

	private static Enrollment map(ResultSet rs, int row) throws SQLException {
		return new Enrollment(rs.getLong("guild_id"), rs.getLong("user_id"), Enrollment.Status.valueOf(rs.getString("status")),
				rs.getInt("consent_version"), Enrollment.DeliveryMode.valueOf(rs.getString("delivery_mode")),
				time(rs, "digest_time"), rs.getString("timezone"), time(rs, "quiet_start"), time(rs, "quiet_end"),
				rs.getInt("max_immediate_per_hour"), rs.getBoolean("skip_native_pings"), rs.getBoolean("dm_available"),
				rs.getBoolean("age_restricted_opt_in"));
	}

	private static LocalTime time(ResultSet rs, String col) throws SQLException {
		Time t = rs.getTime(col);
		return t == null ? null : t.toLocalTime();
	}
}
