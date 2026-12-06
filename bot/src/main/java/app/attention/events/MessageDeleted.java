package app.attention.events;

/** Published after a message's DELETE revision is journaled (F6), so pending notifications are cancelled at once. */
public record MessageDeleted(long guildId, long messageId) {
}
