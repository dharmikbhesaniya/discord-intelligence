package app.attention.profile;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * DEV-28: a member's timing controls: snooze one of their rules or kinds, and follow a topic or keyword for a few days only.
 * Stored as rows of attention_rule like the rest of the profile (data access in {@link AttentionRuleRepository}); every
 * change publishes {@link ProfileChanged}.
 */
@Service
public class ProfileTimingService {

	private final AttentionRuleRepository rules;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;
	private final ProfileService profiles;
	private final JsonMapper json = JsonMapper.builder().build();

	ProfileTimingService(AttentionRuleRepository rules, AuditLog audit, ApplicationEventPublisher events, ProfileService profiles) {
		this.rules = rules;
		this.audit = audit;
		this.events = events;
		this.profiles = profiles;
	}

	/** Far enough ahead to mean "until I resume it". */
	static final Instant UNTIL_RESUMED = Instant.parse("9999-12-31T00:00:00Z");
	public static final int MAX_TEMPORARY = 10;
	public static final int MAX_TEMPORARY_DAYS = 30;

	/**
	 * Pause one of the member's own rules or kinds: it doesn't match until the time is up (or they resume it). Listed in their
	 * settings meanwhile. Matching picks the change up at once; the end takes effect within {@code RuleIndexCache.MAX_AGE}.
	 *
	 * @param duration null = until resumed
	 */
	@Transactional
	public Instant snoozeRule(long guildId, long userId, java.util.UUID ruleId, java.time.Duration duration) {
		Instant until = duration == null ? UNTIL_RESUMED : Instant.now().plus(duration);
		int n = rules.setSnoozedUntil(guildId, userId, ruleId, until);
		if (n == 0) {
			throw new UserError("That isn't one of your rules or kinds.");
		}
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("snoozed", ruleId.toString()));
		events.publishEvent(new ProfileChanged(guildId, userId));
		return until;
	}

	@Transactional
	public void resumeRule(long guildId, long userId, java.util.UUID ruleId) {
		int n = rules.setSnoozedUntil(guildId, userId, ruleId, null);
		if (n == 0) {
			throw new UserError("That isn't one of your rules or kinds.");
		}
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("resumed", ruleId.toString()));
		events.publishEvent(new ProfileChanged(guildId, userId));
	}

	/** The member's rules and kinds that are snoozed now, with when they match again. */
	public Map<java.util.UUID, Instant> snoozes(long guildId, long userId) {
		Map<java.util.UUID, Instant> out = new java.util.LinkedHashMap<>();
		rules.snoozed(guildId, userId).forEach(r -> out.put(r.getRuleId(), r.getSnoozedUntil()));
		return out;
	}

	/** A topic or keyword the member follows for a few days only. */
	public record TemporaryInterest(java.util.UUID id, String type, String value, Instant until) {
	}

	/** Follow a topic or keyword for {@code days} (1–30); it stops by itself. */
	@Transactional
	public java.util.UUID addTemporary(long guildId, long userId, String type, String value, int days) {
		if (!"TOPIC".equals(type) && !"KEYWORD".equals(type)) {
			throw new UserError("Follow a topic or a keyword.");
		}
		if (days < 1 || days > MAX_TEMPORARY_DAYS) {
			throw new UserError("Follow it for 1 to " + MAX_TEMPORARY_DAYS + " days.");
		}
		String v;
		if ("TOPIC".equals(type)) {
			v = value == null ? "" : value.strip();
			profiles.checkTopics(guildId, Set.of(v));
		}
		else {
			List<String> parsed = Keywords.parse(value);
			if (parsed.size() != 1) {
				throw new UserError("Give one keyword or phrase.");
			}
			v = parsed.getFirst();
		}
		long existing = rules.countActiveTemporary(guildId, userId);
		if (existing >= MAX_TEMPORARY) {
			throw new UserError("You can follow at most " + MAX_TEMPORARY + " things temporarily.");
		}
		java.util.UUID id = java.util.UUID.randomUUID();
		rules.insertTemporary(id, guildId, userId, json.writeValueAsString(Map.of("type", type, "value", v)), days);
		audit.record(guildId, userId, "PROFILE_UPDATED", Map.of("temporary", type, "days", days));
		events.publishEvent(new ProfileChanged(guildId, userId));
		return id;
	}

	/** The member's temporary interests that haven't ended, soonest end first. */
	public List<TemporaryInterest> temporary(long guildId, long userId) {
		return rules.activeTemporary(guildId, userId).stream().map(r -> {
			JsonNode c = json.readTree(r.getCondition());
			return new TemporaryInterest(r.getRuleId(), c.get("type").asString(), c.get("value").asString(), r.getExpiresAt());
		}).toList();
	}

	@Transactional
	public boolean removeTemporary(long guildId, long userId, java.util.UUID id) {
		int n = rules.deleteOwn(guildId, userId, AttentionRuleEntity.TEMPORARY, id);
		if (n > 0) {
			events.publishEvent(new ProfileChanged(guildId, userId));
		}
		return n > 0;
	}

	/** Temporary interests that ended are deleted (they no longer match anyway). */
	@org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT10M")
	void purgeExpiredTemporary() {
		rules.deleteEndedTemporary();
	}
}
