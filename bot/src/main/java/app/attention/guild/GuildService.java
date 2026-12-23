package app.attention.guild;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Server install state and server policy (V-CFG-01..06). Business rules here; data access in the guild repositories. */
@Service
public class GuildService {

	static final String STALE = "These settings were changed by someone else in the meantime. Run `/admin setup` again.";
	/** V-CFG-03 ranges (also enforced by database constraints). */
	static final int MAX_RETENTION_DAYS = 365;
	static final int MAX_CONTENT_TTL_HOURS = 72;
	/** Most channels on the included or the skipped list. */
	static final int MAX_LISTED_CHANNELS = 25;
	public static final int MAX_SHARES = 25;

	/** One admin-approved sharing rule (P64): urgent alerts from {@code channelId} go to members with {@code roleId}. */
	public record AlertShare(long channelId, long roleId) {
	}

	private final GuildRepository guildRepo;
	private final GuildPolicyRepository policyRepo;
	private final GuildChannelRepository channelRepo;
	private final AlertShareRepository shareRepo;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;

	GuildService(GuildRepository guildRepo, GuildPolicyRepository policyRepo, GuildChannelRepository channelRepo,
			AlertShareRepository shareRepo, AuditLog audit, ApplicationEventPublisher events) {
		this.guildRepo = guildRepo;
		this.policyRepo = policyRepo;
		this.channelRepo = channelRepo;
		this.shareRepo = shareRepo;
		this.audit = audit;
		this.events = events;
	}

	/** Bot joined (or was already in) a server. Idempotent; a returning server is reactivated with its old policy. */
	@Transactional
	public void installed(long guildId, String name) {
		int changed = guildRepo.upsertActive(guildId, name);
		int created = policyRepo.insertDefault(guildId);
		if (created > 0) {
			audit.record(guildId, 0, "GUILD_INSTALLED", Map.of());
		}
		else if (changed > 0) {
			audit.record(guildId, 0, "GUILD_ACTIVE", Map.of());
		}
	}

	/** Bot removed from the server: stop everything. Data purge after retention arrives in M6 (F13). */
	@Transactional
	public void removed(long guildId) {
		if (guildRepo.markRemoved(guildId) > 0) {
			policyRepo.disableIntelligence(guildId);
			audit.record(guildId, 0, "GUILD_REMOVED", Map.of());
		}
	}

	public GuildPolicy policy(long guildId) {
		return activePolicy(guildId)
				.orElseThrow(() -> new UserError("This server isn't set up yet. Please try again in a moment."));
	}

	/** The policy of an active (installed) server, or empty if unknown or removed. */
	public Optional<GuildPolicy> activePolicy(long guildId) {
		return policyRepo.findActive(guildId).map(p -> p.toPolicy(channels(guildId, "INCLUDE"), channels(guildId, "EXCLUDE")));
	}

	public List<GuildPolicy> activePolicies() {
		return guildRepo.activeGuildIds().stream().map(this::activePolicy).flatMap(Optional::stream).toList();
	}

	/**
	 * F13: delete everything about servers that removed the bot once their retention period is over
	 * (0 days = at the next run). Cascades through every table keyed by the server. Returns purged server ids.
	 */
	@Transactional
	public List<Long> purgeRemoved() {
		List<Long> due = guildRepo.removedPastRetention();
		for (long guildId : due) {
			audit.deleteForGuild(guildId);
			guildRepo.deleteCascading(guildId);
			events.publishEvent(new GuildPurged(guildId));
		}
		if (!due.isEmpty()) {
			guildRepo.deleteOrphanDeadLetters();
		}
		return due;
	}

	public Optional<String> name(long guildId) {
		return guildRepo.findById(guildId).map(GuildEntity::getName);
	}

	/** V-ENR-01: members can only opt in where an admin enabled the bot. */
	public boolean isEnabled(long guildId) {
		return activePolicy(guildId).map(GuildPolicy::intelligenceEnabled).orElse(false);
	}

	@Transactional
	public GuildPolicy setIntelligenceEnabled(long guildId, long actorId, int expectedVersion, boolean enabled) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("intelligence_enabled", enabled));
	}

	@Transactional
	public GuildPolicy setAllowDm(long guildId, long actorId, int expectedVersion, boolean allowDm) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("allow_dm", allowDm));
	}

	/** DEV-27: which optional message sources the bot reads in this server (each off by default). */
	@Transactional
	public GuildPolicy setSources(long guildId, long actorId, int expectedVersion, GuildPolicy.Sources s) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("read_embeds", s.embeds(), "read_attachment_names", s.attachmentNames(),
				"read_forum_tags", s.forumTags(), "read_scheduled_events", s.scheduledEvents(), "read_age_restricted", s.ageRestricted()));
	}

	/**
	 * V-CFG-05: let an external model see (redacted) message text from this server. Callers must have shown the
	 * admin the data-transfer notice and received explicit confirmation.
	 */
	@Transactional
	public GuildPolicy setAllowModel(long guildId, long actorId, int expectedVersion, boolean allow) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("allow_model", allow));
	}

	/** V-CFG-03: ranges are checked here (and again by database constraints). */
	@Transactional
	public GuildPolicy setRetention(long guildId, long actorId, int expectedVersion, int retentionDays, int contentTtlHours) {
		checkRetention(retentionDays, contentTtlHours);
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("retention_days", retentionDays, "content_ttl_hours", contentTtlHours));
	}

	/**
	 * Replace the included channel list. Callers validate type, guild membership and bot access (V-CFG-02)
	 * because that needs live Discord state.
	 */
	@Transactional
	public GuildPolicy setIncludedChannels(long guildId, long actorId, int expectedVersion, Set<Long> channelIds) {
		checkIncluded(channelIds);
		bump(guildId, actorId, expectedVersion, Map.of());
		replaceChannels(guildId, actorId, "INCLUDE", channelIds);
		return policy(guildId);
	}

	/** Read every channel the bot can see (minus skipped ones), or only the selected ones. */
	@Transactional
	public GuildPolicy setAllChannels(long guildId, long actorId, int expectedVersion, boolean all) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("channel_scope", all ? "ALL" : "SELECTED"));
	}

	/** In all-channels mode: also read private channels (members still only hear about channels they can see). */
	@Transactional
	public GuildPolicy setExcludePrivate(long guildId, long actorId, int expectedVersion, boolean exclude) {
		return setAndAudit(guildId, actorId, expectedVersion, Map.of("exclude_private", exclude));
	}

	/** In all-channels mode: channels the bot must never read. */
	@Transactional
	public GuildPolicy setExcludedChannels(long guildId, long actorId, int expectedVersion, Set<Long> channelIds) {
		checkExcluded(channelIds);
		bump(guildId, actorId, expectedVersion, Map.of());
		replaceChannels(guildId, actorId, "EXCLUDE", channelIds);
		return policy(guildId);
	}

	/**
	 * Atomically update multiple server policy settings from a single settings form submission while enforcing
	 * optimistic locking on {@code expectedVersion} (V-CFG-04).
	 */
	@Transactional
	public GuildPolicy updatePolicy(long guildId, long actorId, int expectedVersion, boolean intelligenceEnabled,
			boolean allowDm, boolean allowModel, boolean allChannels, boolean excludePrivate,
			int retentionDays, int contentTtlHours, Set<Long> includedChannels, Set<Long> excludedChannels) {
		checkRetention(retentionDays, contentTtlHours);
		checkIncluded(includedChannels);
		checkExcluded(excludedChannels);
		GuildPolicy before = policy(guildId);
		Map<String, Object> updates = new java.util.LinkedHashMap<>();
		updates.put("intelligence_enabled", intelligenceEnabled);
		updates.put("allow_dm", allowDm);
		updates.put("allow_model", allowModel);
		updates.put("channel_scope", allChannels ? "ALL" : "SELECTED");
		updates.put("exclude_private", excludePrivate);
		updates.put("retention_days", retentionDays);
		updates.put("content_ttl_hours", contentTtlHours);
		bump(guildId, actorId, expectedVersion, updates);
		if (!before.includedChannels().equals(includedChannels)) {
			replaceChannels(guildId, actorId, "INCLUDE", includedChannels);
		}
		if (!before.excludedChannels().equals(excludedChannels)) {
			replaceChannels(guildId, actorId, "EXCLUDE", excludedChannels);
		}
		audit.record(guildId, actorId, "POLICY_UPDATED", updates);
		return policy(guildId);
	}

	/**
	 * Share urgent alerts from a channel with a role, as summaries (no message text, no link), for members who can't
	 * open the channel. Callers check Manage Server live.
	 */
	@Transactional
	public boolean addShare(long guildId, long actorId, long channelId, long roleId) {
		if (shareRepo.countByGuildId(guildId) >= MAX_SHARES) {
			throw new UserError("A server can have at most " + MAX_SHARES + " sharing rules. Remove one first.");
		}
		boolean added = shareRepo.insertIfAbsent(guildId, channelId, roleId, actorId) > 0;
		if (added) {
			audit.record(guildId, actorId, "ALERT_SHARE_ADDED", Map.of("channel", channelId, "role", roleId));
		}
		return added;
	}

	@Transactional
	public boolean removeShare(long guildId, long actorId, long channelId, long roleId) {
		boolean removed = shareRepo.deleteRule(guildId, channelId, roleId) > 0;
		if (removed) {
			audit.record(guildId, actorId, "ALERT_SHARE_REMOVED", Map.of("channel", channelId, "role", roleId));
		}
		return removed;
	}

	public List<AlertShare> shares(long guildId) {
		return shareRepo.findByGuildIdOrderByCreatedAt(guildId).stream().map(s -> new AlertShare(s.getChannelId(), s.getRoleId())).toList();
	}

	/** Roles that urgent alerts from this channel are shared with (threads: pass the parent channel). */
	public Set<Long> shareRoles(long guildId, long channelId) {
		Set<Long> roles = new HashSet<>();
		shareRepo.findByGuildIdAndChannelId(guildId, channelId).forEach(s -> roles.add(s.getRoleId()));
		return roles;
	}

	/** A channel was deleted in Discord: forget it (no user action, no version bump). */
	@Transactional
	public void channelDeleted(long guildId, long channelId) {
		channelRepo.deleteChannel(guildId, channelId);
		shareRepo.deleteChannel(guildId, channelId);
	}

	// ------------------------------------------------------------------ rules shared by the setters

	private GuildPolicy setAndAudit(long guildId, long actorId, int expectedVersion, Map<String, Object> values) {
		bump(guildId, actorId, expectedVersion, values);
		audit.record(guildId, actorId, "POLICY_UPDATED", values);
		return policy(guildId);
	}

	/** V-CFG-04: optimistic lock; the change applies only if nobody saved in between. */
	private void bump(long guildId, long actorId, int expectedVersion, Map<String, Object> values) {
		if (policyRepo.claimVersion(guildId, actorId, expectedVersion) == 0) {
			throw new UserError(STALE);
		}
		if (!values.isEmpty()) {
			GuildPolicyEntity policy = policyRepo.findById(guildId).orElseThrow();
			values.forEach(policy::set);
			policyRepo.saveAndFlush(policy);
		}
	}

	private Set<Long> channels(long guildId, String mode) {
		Set<Long> ids = new HashSet<>();
		channelRepo.findByGuildIdAndMode(guildId, mode).forEach(c -> ids.add(c.getChannelId()));
		return ids;
	}

	private void replaceChannels(long guildId, long actorId, String mode, Set<Long> channelIds) {
		channelRepo.deleteList(guildId, mode);
		channelRepo.saveAllAndFlush(channelIds.stream().map(id -> new GuildChannelEntity(guildId, id, mode)).toList());   // a channel on the other list moves
		audit.record(guildId, actorId, "CHANNELS_UPDATED", Map.of(mode.equals("INCLUDE") ? "included" : "excluded", channelIds.size()));
	}

	private static void checkRetention(int retentionDays, int contentTtlHours) {
		if (retentionDays < 0 || retentionDays > MAX_RETENTION_DAYS) {
			throw new UserError("Retention must be between 0 and " + MAX_RETENTION_DAYS + " days.");
		}
		if (contentTtlHours < 0 || contentTtlHours > MAX_CONTENT_TTL_HOURS) {
			throw new UserError("Message text can be kept for 0 to " + MAX_CONTENT_TTL_HOURS + " hours.");
		}
	}

	private static void checkIncluded(Set<Long> channelIds) {
		if (channelIds.size() > MAX_LISTED_CHANNELS) {
			throw new UserError("You can include at most " + MAX_LISTED_CHANNELS + " channels.");
		}
	}

	private static void checkExcluded(Set<Long> channelIds) {
		if (channelIds.size() > MAX_LISTED_CHANNELS) {
			throw new UserError("You can skip at most " + MAX_LISTED_CHANNELS + " channels.");
		}
	}
}
