package app.attention.events;

import org.springframework.beans.factory.BeanFactory;

/** Test access to the journal's retention query. */
public class RetentionProbe {

	private final EventJournal journal;

	public RetentionProbe(BeanFactory beans) {
		this.journal = beans.getBean(EventJournal.class);
	}

	public int deleteOlderThan(long guildId, int days) {
		return journal.deleteOlderThan(guildId, days);
	}
}
