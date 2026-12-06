package app.attention.discordadapter;

/**
 * Decides which members JDA keeps in memory. Only opted-in members are cached (bot blueprint §4.1):
 * small memory footprint and no data held about people who never asked for the bot.
 * Implemented by the enrollment module; without an implementation nothing is cached.
 */
public interface MemberCacheFilter {

	boolean shouldCache(long guildId, long userId);
}
