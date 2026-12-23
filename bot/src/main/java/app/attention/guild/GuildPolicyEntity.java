package app.attention.guild;

import java.time.Instant;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code guild_policy}: one row per server with the admin's settings. */
@Entity
@Table(name = "guild_policy")
class GuildPolicyEntity {

	/** The settings a policy change may set (the keys also name them in the audit log). */
	static final Set<String> SETTINGS = Set.of("intelligence_enabled", "allow_dm", "allow_model", "retention_days",
			"content_ttl_hours", "channel_scope", "exclude_private", "read_embeds", "read_attachment_names", "read_forum_tags",
			"read_scheduled_events", "read_age_restricted");

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Column(name = "intelligence_enabled", nullable = false)
	private boolean intelligenceEnabled;

	@Column(name = "allow_dm", nullable = false)
	private boolean allowDm;

	@Column(name = "allow_model", nullable = false)
	private boolean allowModel;

	@Column(name = "exclude_private", nullable = false)
	private boolean excludePrivate;

	@Column(name = "content_ttl_hours", nullable = false)
	private int contentTtlHours;

	@Column(name = "retention_days", nullable = false)
	private int retentionDays;

	/** Optimistic lock (V-CFG-04); raised only by {@link GuildPolicyRepository#claimVersion}. */
	@Column(name = "version", nullable = false)
	private int version;

	@Column(name = "updated_by")
	private Long updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	/** ALL or SELECTED. */
	@Column(name = "channel_scope", nullable = false)
	private String channelScope;

	@Column(name = "read_embeds", nullable = false)
	private boolean readEmbeds;

	@Column(name = "read_attachment_names", nullable = false)
	private boolean readAttachmentNames;

	@Column(name = "read_forum_tags", nullable = false)
	private boolean readForumTags;

	@Column(name = "read_scheduled_events", nullable = false)
	private boolean readScheduledEvents;

	@Column(name = "read_age_restricted", nullable = false)
	private boolean readAgeRestricted;

	protected GuildPolicyEntity() {
	}

	/** Set one setting by its name in {@link #SETTINGS}; values are typed, never SQL. */
	void set(String setting, Object value) {
		switch (setting) {
			case "intelligence_enabled" -> intelligenceEnabled = (Boolean) value;
			case "allow_dm" -> allowDm = (Boolean) value;
			case "allow_model" -> allowModel = (Boolean) value;
			case "exclude_private" -> excludePrivate = (Boolean) value;
			case "retention_days" -> retentionDays = (Integer) value;
			case "content_ttl_hours" -> contentTtlHours = (Integer) value;
			case "channel_scope" -> channelScope = (String) value;
			case "read_embeds" -> readEmbeds = (Boolean) value;
			case "read_attachment_names" -> readAttachmentNames = (Boolean) value;
			case "read_forum_tags" -> readForumTags = (Boolean) value;
			case "read_scheduled_events" -> readScheduledEvents = (Boolean) value;
			case "read_age_restricted" -> readAgeRestricted = (Boolean) value;
			default -> throw new IllegalArgumentException("not a policy setting: " + setting);
		}
	}

	/** The domain view, with the channel lists loaded separately. */
	GuildPolicy toPolicy(Set<Long> included, Set<Long> excluded) {
		return new GuildPolicy(guildId, intelligenceEnabled, allowDm, contentTtlHours, retentionDays, version, included, allowModel,
				"ALL".equals(channelScope), excludePrivate, excluded,
				new GuildPolicy.Sources(readEmbeds, readAttachmentNames, readForumTags, readScheduledEvents, readAgeRestricted));
	}
}
