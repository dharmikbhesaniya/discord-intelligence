package app.attention.guild;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Server install state and server policy (V-CFG-01..06). */
@Service
public class GuildService {

	static final String STALE = "These settings were changed by someone else in the meantime. Run `/admin setup` again.";

	private final JdbcClient jdbc;
	private final AuditLog audit;
	private final org.springframework.context.ApplicationEventPublisher events;

	GuildService(JdbcClient jdbc, AuditLog audit, org.springframework.context.ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.events = events;
	}

	/** Bot joined (or was already in) a server. Idempotent; a returning server is reactivated with its old policy. */
	@Transactional
	public void installed(long guildId, String name) {
		int changed = jdbc.sql("""
				insert into guild (guild_id, name, status) values (?, ?, 'ACTIVE')
				on conflict (guild_id) do update set name = excluded.name, status = 'ACTIVE', removed_at = null
				where guild.status <> 'ACTIVE' or guild.name <> excluded.name""")
				.params(guildId, name).update();
		int created = jdbc.sql("insert into guild_policy (guild_id) values (?) on conflict do nothing").param(guildId).update();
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
		int n = jdbc.sql("update guild set status = 'REMOVED', removed_at = now() where guild_id = ? and status = 'ACTIVE'")
				.param(guildId).update();
		if (n > 0) {
			jdbc.sql("update guild_policy set intelligence_enabled = false where guild_id = ?").param(guildId).update();
			audit.record(guildId, 0, "GUILD_REMOVED", Map.of());
		}
	}

	public GuildPolicy policy(long guildId) {
		return activePolicy(guildId)
				.orElseThrow(() -> new UserError("This server isn't set up yet. Please try again in a moment."));
	}

	/** The policy of an active (installed) server, or empty if unknown or removed. */
	public Optional<GuildPolicy> activePolicy(long guildId) {
		return jdbc.sql("""
				select p.guild_id, p.intelligence_enabled, p.allow_dm, p.content_ttl_hours, p.retention_days, p.version, p.allow_model,
				    p.channel_scope = 'ALL', p.exclude_private, p.read_embeds, p.read_attachment_names, p.read_forum_tags,
				    p.read_scheduled_events, p.read_age_restricted
				from guild_policy p join guild g using (guild_id) where p.guild_id = ? and g.status = 'ACTIVE'""")
				.param(guildId)
				.query((rs, i) -> new GuildPolicy(rs.getLong(1), rs.getBoolean(2), rs.getBoolean(3), rs.getInt(4), rs.getInt(5),
						rs.getInt(6), channels(guildId, "INCLUDE"), rs.getBoolean(7), rs.getBoolean(8), rs.getBoolean(9),
						channels(guildId, "EXCLUDE"),
						new GuildPolicy.Sources(rs.getBoolean(10), rs.getBoolean(11), rs.getBoolean(12), rs.getBoolean(13), rs.getBoolean(14))))
				.optional();
	}

	public java.util.List<GuildPolicy> activePolicies() {
		return jdbc.sql("select guild_id from guild where status = 'ACTIVE'").query(Long.class).list().stream()
				.map(this::activePolicy).flatMap(Optional::stream).toList();
	}

	/**
	 * F13: delete everything about servers that removed the bot once their retention period is over
	 * (0 days = at the next run). Cascades through every table keyed by the server. Returns purged server ids.
	 */
	@Transactional
	public java.util.List<Long> purgeRemoved() {
		java.util.List<Long> due = jdbc.sql("""
				select g.guild_id from guild g join guild_policy p using (guild_id)
				where g.status = 'REMOVED' and g.removed_at + make_interval(days => p.retention_days) <= now()""")
				.query(Long.class).list();
		for (long guildId : due) {
			jdbc.sql("delete from audit_log where guild_id = ?").param(guildId).update();
			jdbc.sql("delete from guild where guild_id = ?").param(guildId).update();
			events.publishEvent(new GuildPurged(guildId));
		}
		if (!due.isEmpty()) {
			jdbc.sql("delete from dead_letter d where d.event_id is not null and not exists (select 1 from source_event s where s.event_id = d.event_id)").update();
		}
		return due;
	}

	public Optional<String> name(long guildId) {
		return jdbc.sql("select name from guild where guild_id = ?").param(guildId).query(String.class).optional();
	}

	/** V-ENR-01: members can only opt in where an admin enabled the bot. */
	public boolean isEnabled(long guildId) {
		return jdbc.sql("""
				select p.intelligence_enabled from guild_policy p join guild g using (guild_id)
				where p.guild_id = ? and g.status = 'ACTIVE'""")
				.param(guildId).query(Boolean.class).optional().orElse(false);
	}

	@Transactional
	public GuildPolicy setIntelligenceEnabled(long guildId, long actorId, int expectedVersion, boolean enabled) {
		bump(guildId, actorId, expectedVersion, Map.of("intelligence_enabled", enabled));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("intelligence_enabled", enabled));
		return policy(guildId);
	}

	@Transactional
	public GuildPolicy setAllowDm(long guildId, long actorId, int expectedVersion, boolean allowDm) {
		bump(guildId, actorId, expectedVersion, Map.of("allow_dm", allowDm));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("allow_dm", allowDm));
		return policy(guildId);
	}

	/** DEV-27: which optional message sources the bot reads in this server (each off by default). */
	@Transactional
	public GuildPolicy setSources(long guildId, long actorId, int expectedVersion, GuildPolicy.Sources s) {
		Map<String, Object> values = Map.of("read_embeds", s.embeds(), "read_attachment_names", s.attachmentNames(),
				"read_forum_tags", s.forumTags(), "read_scheduled_events", s.scheduledEvents(), "read_age_restricted", s.ageRestricted());
		bump(guildId, actorId, expectedVersion, values);
		audit.record(guildId, actorId, "POLICY_UPDATED", values);
		return policy(guildId);
	}

	/**
	 * V-CFG-05: let an external model see (redacted) message text from this server. Callers must have shown the
	 * admin the data-transfer notice and received explicit confirmation.
	 */
	@Transactional
	public GuildPolicy setAllowModel(long guildId, long actorId, int expectedVersion, boolean allow) {
		bump(guildId, actorId, expectedVersion, Map.of("allow_model", allow));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("allow_model", allow));
		return policy(guildId);
	}

	/** V-CFG-03: ranges are checked here (and again by database constraints). */
	@Transactional
	public GuildPolicy setRetention(long guildId, long actorId, int expectedVersion, int retentionDays, int contentTtlHours) {
		if (retentionDays < 0 || retentionDays > 365) {
			throw new UserError("Retention must be between 0 and 365 days.");
		}
		if (contentTtlHours < 0 || contentTtlHours > 72) {
			throw new UserError("Message text can be kept for 0 to 72 hours.");
		}
		bump(guildId, actorId, expectedVersion, Map.of("retention_days", retentionDays, "content_ttl_hours", contentTtlHours));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("retention_days", retentionDays, "content_ttl_hours", contentTtlHours));
		return policy(guildId);
	}

	/**
	 * Replace the included channel list. Callers validate type, guild membership and bot access (V-CFG-02)
	 * because that needs live Discord state.
	 */
	@Transactional
	public GuildPolicy setIncludedChannels(long guildId, long actorId, int expectedVersion, Set<Long> channelIds) {
		if (channelIds.size() > 25) {
			throw new UserError("You can include at most 25 channels.");
		}
		bump(guildId, actorId, expectedVersion, Map.of());
		jdbc.sql("delete from guild_channel_policy where guild_id = ? and mode = 'INCLUDE'").param(guildId).update();
		for (long channelId : channelIds) {
			jdbc.sql("""
					insert into guild_channel_policy (guild_id, channel_id, mode) values (?, ?, 'INCLUDE')
					on conflict (guild_id, channel_id) do update set mode = excluded.mode""")              // the latest choice wins
					.params(guildId, channelId).update();
		}
		audit.record(guildId, actorId, "CHANNELS_UPDATED", Map.of("included", channelIds.size()));
		return policy(guildId);
	}

	/** Read every channel the bot can see (minus skipped ones), or only the selected ones. */
	@Transactional
	public GuildPolicy setAllChannels(long guildId, long actorId, int expectedVersion, boolean all) {
		bump(guildId, actorId, expectedVersion, Map.of("channel_scope", all ? "ALL" : "SELECTED"));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("channel_scope", all ? "ALL" : "SELECTED"));
		return policy(guildId);
	}

	/** In all-channels mode: also read private channels (members still only hear about channels they can see). */
	@Transactional
	public GuildPolicy setExcludePrivate(long guildId, long actorId, int expectedVersion, boolean exclude) {
		bump(guildId, actorId, expectedVersion, Map.of("exclude_private", exclude));
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of("exclude_private", exclude));
		return policy(guildId);
	}

	/** In all-channels mode: channels the bot must never read. */
	@Transactional
	public GuildPolicy setExcludedChannels(long guildId, long actorId, int expectedVersion, Set<Long> channelIds) {
		if (channelIds.size() > 25) {
			throw new UserError("You can skip at most 25 channels.");
		}
		bump(guildId, actorId, expectedVersion, Map.of());
		jdbc.sql("delete from guild_channel_policy where guild_id = ? and mode = 'EXCLUDE'").param(guildId).update();
		for (long channelId : channelIds) {
			jdbc.sql("""
					insert into guild_channel_policy (guild_id, channel_id, mode) values (?, ?, 'EXCLUDE')
					on conflict (guild_id, channel_id) do update set mode = excluded.mode""")              // the latest choice wins
					.params(guildId, channelId).update();
		}
		audit.record(guildId, actorId, "CHANNELS_UPDATED", Map.of("excluded", channelIds.size()));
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
		if (retentionDays < 0 || retentionDays > 365) {
			throw new UserError("Retention must be between 0 and 365 days.");
		}
		if (contentTtlHours < 0 || contentTtlHours > 72) {
			throw new UserError("Message text can be kept for 0 to 72 hours.");
		}
		if (includedChannels.size() > 25) {
			throw new UserError("You can include at most 25 channels.");
		}
		if (excludedChannels.size() > 25) {
			throw new UserError("You can skip at most 25 channels.");
		}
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
			jdbc.sql("delete from guild_channel_policy where guild_id = ? and mode = 'INCLUDE'").param(guildId).update();
			for (long channelId : includedChannels) {
				jdbc.sql("""
						insert into guild_channel_policy (guild_id, channel_id, mode) values (?, ?, 'INCLUDE')
						on conflict (guild_id, channel_id) do update set mode = excluded.mode""")
						.params(guildId, channelId).update();
			}
			audit.record(guildId, actorId, "CHANNELS_UPDATED", Map.of("included", includedChannels.size()));
		}
		if (!before.excludedChannels().equals(excludedChannels)) {
			jdbc.sql("delete from guild_channel_policy where guild_id = ? and mode = 'EXCLUDE'").param(guildId).update();
			for (long channelId : excludedChannels) {
				jdbc.sql("""
						insert into guild_channel_policy (guild_id, channel_id, mode) values (?, ?, 'EXCLUDE')
						on conflict (guild_id, channel_id) do update set mode = excluded.mode""")
						.params(guildId, channelId).update();
			}
			audit.record(guildId, actorId, "CHANNELS_UPDATED", Map.of("excluded", excludedChannels.size()));
		}
		audit.record(guildId, actorId, "POLICY_UPDATED", Map.of(
				"intelligence_enabled", intelligenceEnabled,
				"allow_dm", allowDm,
				"allow_model", allowModel,
				"channel_scope", allChannels ? "ALL" : "SELECTED",
				"exclude_private", excludePrivate,
				"retention_days", retentionDays,
				"content_ttl_hours", contentTtlHours));
		return policy(guildId);
	}

	/** One admin-approved sharing rule (P64): urgent alerts from {@code channelId} go to members with {@code roleId}. */
	public record AlertShare(long channelId, long roleId) {
	}

	public static final int MAX_SHARES = 25;

	/**
	 * Share urgent alerts from a channel with a role, as summaries (no message text, no link), for members who can't
	 * open the channel. Callers check Manage Server live.
	 */
	@Transactional
	public boolean addShare(long guildId, long actorId, long channelId, long roleId) {
		long n = jdbc.sql("select count(*) from guild_alert_share where guild_id = ?").param(guildId).query(Long.class).single();
		if (n >= MAX_SHARES) {
			throw new UserError("A server can have at most " + MAX_SHARES + " sharing rules. Remove one first.");
		}
		int added = jdbc.sql("insert into guild_alert_share (guild_id, channel_id, role_id, created_by) values (?, ?, ?, ?) on conflict do nothing")
				.params(guildId, channelId, roleId, actorId).update();
		if (added > 0) {
			audit.record(guildId, actorId, "ALERT_SHARE_ADDED", Map.of("channel", channelId, "role", roleId));
		}
		return added > 0;
	}

	@Transactional
	public boolean removeShare(long guildId, long actorId, long channelId, long roleId) {
		int n = jdbc.sql("delete from guild_alert_share where guild_id = ? and channel_id = ? and role_id = ?")
				.params(guildId, channelId, roleId).update();
		if (n > 0) {
			audit.record(guildId, actorId, "ALERT_SHARE_REMOVED", Map.of("channel", channelId, "role", roleId));
		}
		return n > 0;
	}

	public java.util.List<AlertShare> shares(long guildId) {
		return jdbc.sql("select channel_id, role_id from guild_alert_share where guild_id = ? order by created_at")
				.param(guildId).query((rs, i) -> new AlertShare(rs.getLong(1), rs.getLong(2))).list();
	}

	/** Roles that urgent alerts from this channel are shared with (threads: pass the parent channel). */
	public Set<Long> shareRoles(long guildId, long channelId) {
		return new HashSet<>(jdbc.sql("select role_id from guild_alert_share where guild_id = ? and channel_id = ?")
				.params(guildId, channelId).query(Long.class).list());
	}

	/** A channel was deleted in Discord: forget it (no user action, no version bump). */
	@Transactional
	public void channelDeleted(long guildId, long channelId) {
		jdbc.sql("delete from guild_channel_policy where guild_id = ? and channel_id = ?").params(guildId, channelId).update();
		jdbc.sql("delete from guild_alert_share where guild_id = ? and channel_id = ?").params(guildId, channelId).update();
	}

	/** Columns {@link #bump} may set. Column names never come from input; every value is a bound parameter. */
	private static final Set<String> POLICY_COLUMNS = Set.of("intelligence_enabled", "allow_dm", "allow_model", "retention_days",
			"content_ttl_hours", "channel_scope", "exclude_private", "read_embeds", "read_attachment_names", "read_forum_tags",
			"read_scheduled_events", "read_age_restricted");

	/** V-CFG-04: optimistic lock; the change applies only if nobody saved in between. */
	private void bump(long guildId, long actorId, int expectedVersion, Map<String, Object> values) {
		StringBuilder set = new StringBuilder();
		java.util.List<Object> params = new java.util.ArrayList<>();
		for (var e : new java.util.TreeMap<>(values).entrySet()) {
			if (!POLICY_COLUMNS.contains(e.getKey())) {
				throw new IllegalArgumentException("not a policy column: " + e.getKey());
			}
			set.append(e.getKey()).append(" = ?, ");
			params.add(e.getValue());
		}
		params.addAll(java.util.List.of(actorId, guildId, expectedVersion));
		int n = jdbc.sql("update guild_policy set " + set + "version = version + 1, updated_by = ?, updated_at = now() where guild_id = ? and version = ?")
				.params(params.toArray()).update();
		if (n == 0) {
			throw new UserError(STALE);
		}
	}

	private Set<Long> channels(long guildId, String mode) {
		return new HashSet<>(jdbc.sql("select channel_id from guild_channel_policy where guild_id = ? and mode = ?")
				.params(guildId, mode).query(Long.class).list());
	}
}
