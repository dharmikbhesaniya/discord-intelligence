package app.attention.guild;

import java.util.Set;

/**
 * A server's settings: what the bot may process there (blueprint §7 guild_policy + channel policy).
 *
 * @param allChannels      read every channel the bot can see, except {@code excludedChannels}; otherwise only {@code includedChannels}
 * @param excludePrivate   in all-channels mode, skip channels that @everyone can't see
 */
public record GuildPolicy(long guildId, boolean intelligenceEnabled, boolean allowDm, int contentTtlHours,
		int retentionDays, int version, Set<Long> includedChannels, boolean allowModel, boolean allChannels,
		boolean excludePrivate, Set<Long> excludedChannels, Sources sources) {

	/**
	 * DEV-27: optional message sources, each off until an admin turns it on.
	 *
	 * @param embeds          text of rich embeds (title, description, fields, footer), e.g. alerts from allowed webhooks; never
	 *                        link previews
	 * @param attachmentNames file names of attachments, never their contents
	 * @param forumTags       the tags applied to a forum post
	 * @param scheduledEvents the server's scheduled events (created, changed, cancelled)
	 * @param ageRestricted   age-restricted (NSFW) channels; even then, only members who turned them on themselves hear about them
	 */
	public record Sources(boolean embeds, boolean attachmentNames, boolean forumTags, boolean scheduledEvents, boolean ageRestricted) {

		public static final Sources NONE = new Sources(false, false, false, false, false);

		public Sources(boolean embeds, boolean attachmentNames, boolean forumTags, boolean scheduledEvents) {
			this(embeds, attachmentNames, forumTags, scheduledEvents, false);
		}

		/** The same switches with one flipped: embeds, files, tags, events or age. */
		public Sources toggle(String key) {
			return switch (key) {
				case "embeds" -> new Sources(!embeds, attachmentNames, forumTags, scheduledEvents, ageRestricted);
				case "files" -> new Sources(embeds, !attachmentNames, forumTags, scheduledEvents, ageRestricted);
				case "tags" -> new Sources(embeds, attachmentNames, !forumTags, scheduledEvents, ageRestricted);
				case "events" -> new Sources(embeds, attachmentNames, forumTags, !scheduledEvents, ageRestricted);
				case "age" -> new Sources(embeds, attachmentNames, forumTags, scheduledEvents, !ageRestricted);
				default -> throw new IllegalArgumentException("unknown source: " + key);
			};
		}
	}

	public GuildPolicy(long guildId, boolean intelligenceEnabled, boolean allowDm, int contentTtlHours, int retentionDays, int version,
			Set<Long> includedChannels, boolean allowModel, boolean allChannels, boolean excludePrivate, Set<Long> excludedChannels) {
		this(guildId, intelligenceEnabled, allowDm, contentTtlHours, retentionDays, version, includedChannels, allowModel, allChannels,
				excludePrivate, excludedChannels, Sources.NONE);
	}

	public GuildPolicy(long guildId, boolean intelligenceEnabled, boolean allowDm, int contentTtlHours, int retentionDays, int version,
			Set<Long> includedChannels, boolean allowModel) {
		this(guildId, intelligenceEnabled, allowDm, contentTtlHours, retentionDays, version, includedChannels, allowModel, false, true,
				Set.of(), Sources.NONE);
	}

	/**
	 * DEV-27: may the bot use this journaled item? Scheduled events have no message channel of their own to scope by: their
	 * switch is the scope. Messages: the channel scope, as {@link #reads}.
	 */
	public boolean readsSource(long channelId, boolean privateChannel, String origin) {
		return "SCHEDULED_EVENT".equals(origin) ? sources.scheduledEvents() : reads(channelId, privateChannel);
	}

	/** V-ING-04: may the bot read this channel? Threads pass their parent channel. */
	public boolean reads(long channelId, boolean privateChannel) {
		if (!allChannels) {
			return includedChannels.contains(channelId);
		}
		return !excludedChannels.contains(channelId) && !(privateChannel && excludePrivate);
	}
}
