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
	private final app.attention.guild.GuildService guilds;

	ContentPurgeJob(EventJournal journal, app.attention.guild.GuildService guilds) {
		this.journal = journal;
		this.guilds = guilds;
	}

	/** Retention: removed servers are purged after their period (F13); active servers drop old messages (cascades to decisions). */
	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT2M")
	void retention() {
		int purged = guilds.purgeRemoved().size();
		int old = 0;
		for (var p : guilds.activePolicies()) {
			old += journal.deleteOlderThan(p.guildId(), p.retentionDays());
		}
		if (purged + old > 0) {
			log.info("Retention: purged {} removed server(s), deleted {} old message revision(s)", purged, old);
		}
	}

	@Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
	void purge() {
		int n = journal.purgeExpiredContent();
		if (n > 0) {
			log.info("Removed expired text from {} message revision(s)", n);
		}
	}
}
