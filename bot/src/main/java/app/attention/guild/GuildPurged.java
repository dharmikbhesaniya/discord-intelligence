package app.attention.guild;

/** Published after all data of a removed server was deleted (F13), so in-memory caches drop it too. */
public record GuildPurged(long guildId) {
}
