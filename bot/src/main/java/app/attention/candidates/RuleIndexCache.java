package app.attention.candidates;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.enrollment.EnrollmentChanged;
import app.attention.enrollment.OptedInMembers;
import app.attention.profile.TopicCatalog;
import app.attention.profile.ProfileChanged;
import app.attention.profile.ProfileService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * One compiled {@link RuleIndex} per server, rebuilt on the next message after any committed change (V-RULE-07),
 * and at least every {@link #MAX_AGE} as a safety net against changes made without an event.
 */
@Component
class RuleIndexCache {

	static final Duration MAX_AGE = Duration.ofMinutes(5);

	private record Entry(RuleIndex index, Instant builtAt) {
	}

	private final OptedInMembers optedIn;
	private final ProfileService profiles;
	private final TopicCatalog topics;
	private final Map<Long, Entry> byGuild = new ConcurrentHashMap<>();

	RuleIndexCache(OptedInMembers optedIn, ProfileService profiles, TopicCatalog topics) {
		this.optedIn = optedIn;
		this.profiles = profiles;
		this.topics = topics;
	}

	RuleIndex get(long guildId) {
		Instant now = Instant.now();
		return byGuild.compute(guildId, (g, old) -> {
			if (old != null && old.builtAt().plus(MAX_AGE).isAfter(now)) {
				return old;
			}
			var members = optedIn.of(g);
			return new Entry(RuleIndex.compile(members, profiles.profiles(g, members), topics.termsFor(g)), now);
		}).index();
	}

	@org.springframework.context.event.EventListener
	void on(app.attention.guild.GuildPurged e) {
		byGuild.remove(e.guildId());
	}

	void clear() {
		byGuild.clear();
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	void on(ProfileChanged e) {
		byGuild.remove(e.guildId());
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	void on(EnrollmentChanged e) {
		byGuild.remove(e.guildId());
	}
}
