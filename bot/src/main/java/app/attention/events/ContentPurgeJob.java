package app.attention.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** V-PRIV-02: clears expired message text every 10 minutes (TTL is hours, so at most 10 minutes late). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class ContentPurgeJob {

	private static final Logger log = LoggerFactory.getLogger(ContentPurgeJob.class);

	private final EventJournal journal;

	ContentPurgeJob(EventJournal journal) {
		this.journal = journal;
	}

	@Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
	void purge() {
		int n = journal.purgeExpiredContent();
		if (n > 0) {
			log.info("Removed expired text from {} message revision(s)", n);
		}
	}
}
