package app.attention.guild;

import java.util.Set;

/** A server's settings: what the bot may process there (blueprint §7 guild_policy + channel policy). */
public record GuildPolicy(long guildId, boolean intelligenceEnabled, boolean allowDm, int contentTtlHours,
		int retentionDays, int version, Set<Long> includedChannels, boolean allowModel) {
}
