package app.attention.guild;

/** Implemented by the enrollment module so /admin status can show a count without a module cycle. */
public interface OptedInCounter {

	long countOptedIn(long guildId);
}
