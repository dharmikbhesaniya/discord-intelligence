package app.attention.enrollment;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import app.attention.profile.ProfileService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opt-in, pause, resume, forget and delivery settings (F3, F11, F12; V-ENR-01..03, V-PRIV-03). Business rules here; data
 * access in {@link MemberEnrollmentRepository}.
 */
@Service
public class EnrollmentService implements OptedInCounter {

	/** Bump when the consent text changes; members are asked again (V-ENR-03). */
	public static final int CONSENT_VERSION = 1;
	/** Range of the hourly cap on immediate alerts (also a database constraint). */
	static final int MIN_HOURLY_CAP = 1;
	static final int MAX_HOURLY_CAP = 30;

	private final MemberEnrollmentRepository repo;
	private final GuildService guilds;
	private final ProfileService profiles;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;

	EnrollmentService(MemberEnrollmentRepository repo, GuildService guilds, ProfileService profiles, AuditLog audit,
			ApplicationEventPublisher events) {
		this.repo = repo;
		this.guilds = guilds;
		this.profiles = profiles;
		this.audit = audit;
		this.events = events;
	}

	public Optional<Enrollment> find(long guildId, long userId) {
		return repo.findById(new MemberEnrollmentEntity.Key(guildId, userId)).map(MemberEnrollmentEntity::toEnrollment);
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
		repo.upsertOptedIn(guildId, userId, CONSENT_VERSION, mode.name());
		profiles.setTopics(guildId, userId, topics, profiles.profile(guildId, userId).mutedTopics());
		profiles.setEventTypes(guildId, userId, eventTypes);
		audit.record(guildId, userId, "MEMBER_OPTED_IN", Map.of("consent_version", CONSENT_VERSION));
		events.publishEvent(new EnrollmentChanged(guildId, userId, Enrollment.Status.OPTED_IN));
		return find(guildId, userId).orElseThrow();
	}

	@Transactional
	public void pause(long guildId, long userId) {
		requireEnrolled(guildId, userId);
		setStatus(guildId, userId, Enrollment.Status.PAUSED, "MEMBER_PAUSED");
	}

	@Transactional
	public void resume(long guildId, long userId) {
		requireEnrolled(guildId, userId);
		setStatus(guildId, userId, Enrollment.Status.OPTED_IN, "MEMBER_RESUMED");
		// P70: resuming is how a member says "try DMs again" after turning them back on in Discord.
		repo.markDmAvailable(guildId, userId);
	}

	/** Member left the server: stop processing for them; data kept until retention or /attention forget. */
	@Transactional
	public void memberLeft(long guildId, long userId) {
		int n = repo.markLeft(guildId, userId);
		if (n > 0) {
			audit.record(guildId, userId, "MEMBER_LEFT", Map.of());
			events.publishEvent(new EnrollmentChanged(guildId, userId, Enrollment.Status.LEFT));
		}
	}

	/** F12 / V-PRIV-03: delete everything about this member in this server. The audit row holds counts only. */
	@Transactional
	public int forget(long guildId, long userId) {
		int rules = profiles.deleteAll(guildId, userId);
		int enrollment = repo.deleteMember(guildId, userId);
		audit.record(guildId, userId, "MEMBER_FORGOTTEN", Map.of("rules_deleted", rules, "enrollment_deleted", enrollment));
		events.publishEvent(new EnrollmentChanged(guildId, userId, null));
		return rules + enrollment;
	}

	@Transactional
	public void setDeliveryMode(long guildId, long userId, Enrollment.DeliveryMode mode) {
		requireEnrolled(guildId, userId);
		repo.setDeliveryMode(guildId, userId, mode.name());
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
		repo.setSchedule(guildId, userId, s.digestTime(), s.quietStart(), s.quietEnd(), s.timezone(), s.hourlyCap());
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("schedule", true));
	}

	/** V-DLV-04: Discord refused a DM (privacy settings); stop trying until the member resumes or opts in again (P70). */
	@Transactional
	public void markDmUnavailable(long guildId, long userId) {
		repo.markDmUnavailable(guildId, userId);
	}

	/** DEV-25: every server this member has settings in (any status), oldest first. */
	public List<Enrollment> allFor(long userId) {
		return repo.findByUserIdOrderByGuildId(userId).stream().map(MemberEnrollmentEntity::toEnrollment).toList();
	}

	/** Opted-in members in active servers who get digests (not QUIET). The caller checks each member's local date. */
	public List<Enrollment> digestCandidates() {
		return repo.digestCandidates().stream().map(MemberEnrollmentEntity::toEnrollment).toList();
	}

	public Optional<LocalDate> lastDigestOn(long guildId, long userId) {
		return repo.findById(new MemberEnrollmentEntity.Key(guildId, userId)).map(MemberEnrollmentEntity::getLastDigestOn);
	}

	public void markDigestSent(long guildId, long userId, LocalDate localDate) {
		repo.setLastDigestOn(guildId, userId, localDate);
	}

	/** Feedback suggestion: lower the hourly limit (V-FB-03, applied only on [Apply]). */
	/**
	 * When the member is @mentioned, Discord already pings them. True (the default): the bot doesn't send a second DM about
	 * it. False: the bot DMs them too (its usual rules still decide).
	 */
	@Transactional
	public void setSkipNativePings(long guildId, long userId, boolean skip) {
		requireEnrolled(guildId, userId);
		repo.setSkipNativePings(guildId, userId, skip);
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("skip_native_pings", skip));
	}

	/** Hear about age-restricted (NSFW) channels this member can view, where the server allows them. Off by default. */
	@Transactional
	public void setAgeRestrictedOptIn(long guildId, long userId, boolean optIn) {
		requireEnrolled(guildId, userId);
		repo.setAgeRestrictedOptIn(guildId, userId, optIn);
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("age_restricted_opt_in", optIn));
	}

	/** Members of this server who turned age-restricted channels on. */
	public Set<Long> ageRestrictedOptIns(long guildId) {
		return new HashSet<>(repo.ageRestrictedOptInUserIds(guildId));
	}

	@Transactional
	public void setHourlyCap(long guildId, long userId, int cap) {
		requireEnrolled(guildId, userId);
		repo.setHourlyCap(guildId, userId, Math.max(MIN_HOURLY_CAP, Math.min(MAX_HOURLY_CAP, cap)));
		audit.record(guildId, userId, "NOTIFICATIONS_UPDATED", Map.of("hourly_cap", cap, "source", "feedback"));
	}

	@Override
	public long countOptedIn(long guildId) {
		return repo.countByGuildIdAndStatus(guildId, Enrollment.Status.OPTED_IN.name());
	}

	private void setStatus(long guildId, long userId, Enrollment.Status status, String action) {
		repo.setStatus(guildId, userId, status.name());
		audit.record(guildId, userId, action, Map.of());
		events.publishEvent(new EnrollmentChanged(guildId, userId, status));
	}
}
