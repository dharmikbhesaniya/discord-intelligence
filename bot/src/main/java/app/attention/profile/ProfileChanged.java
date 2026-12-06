package app.attention.profile;

/** Published after a member's profile rules change, so compiled rule indexes can be rebuilt (V-RULE-07). */
public record ProfileChanged(long guildId, long userId) {
}
