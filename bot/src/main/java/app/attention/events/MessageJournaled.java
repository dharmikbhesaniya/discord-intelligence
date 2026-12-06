package app.attention.events;

/**
 * Published right after a new message revision is journaled. Carries the text in memory so processing works
 * even when the server keeps no text at rest (TTL 0). Processing is idempotent and also driven by a sweeper,
 * so losing this event delays a message but never drops it.
 */
public record MessageJournaled(JournaledMessage message) {
}
