package app.attention.events;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Test access to the journal's retention query. */
public class RetentionProbe {

	private final EventJournal journal;

	public RetentionProbe(JdbcClient jdbc) {
		this.journal = new EventJournal(jdbc, null);
	}

	public int deleteOlderThan(long guildId, int days) {
		return journal.deleteOlderThan(guildId, days);
	}
}
