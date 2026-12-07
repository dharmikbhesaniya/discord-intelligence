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
		boolean excludePrivate, Set<Long> excludedChannels) {

	public GuildPolicy(long guildId, boolean intelligenceEnabled, boolean allowDm, int contentTtlHours, int retentionDays, int version,
			Set<Long> includedChannels, boolean allowModel) {
		this(guildId, intelligenceEnabled, allowDm, contentTtlHours, retentionDays, version, includedChannels, allowModel, false, true,
				Set.of());
	}

	/** V-ING-04: may the bot read this channel? Threads pass their parent channel. */
	public boolean reads(long channelId, boolean privateChannel) {
		if (!allChannels) {
			return includedChannels.contains(channelId);
		}
		return !excludedChannels.contains(channelId) && !(privateChannel && excludePrivate);
	}
}
