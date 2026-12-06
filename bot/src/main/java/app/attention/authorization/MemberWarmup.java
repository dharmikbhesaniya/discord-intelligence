package app.attention.authorization;

import java.util.Set;

import app.attention.enrollment.EnrollmentChanged;
import app.attention.enrollment.OptedInMembers;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Loads opted-in members into JDA's cache: at startup (the cache starts empty) and right after someone opts
 * in or resumes. Without this their access could not be checked and they would never be notified.
 */
@Component
class MemberWarmup extends ListenerAdapter {

	private static final Logger log = LoggerFactory.getLogger(MemberWarmup.class);

	private final OptedInMembers optedIn;
	private final ObjectProvider<JDA> jda;

	MemberWarmup(OptedInMembers optedIn, ObjectProvider<JDA> jda) {
		this.optedIn = optedIn;
		this.jda = jda;
	}

	@Override
	public void onGuildReady(GuildReadyEvent event) {
		Guild guild = event.getGuild();
		Set<Long> ids = optedIn.of(guild.getIdLong());
		if (ids.isEmpty()) {
			return;
		}
		guild.retrieveMembersByIds(ids.stream().mapToLong(Long::longValue).toArray())
				.onSuccess(members -> log.info("Loaded {} of {} opted-in member(s) in guild {}", members.size(), ids.size(), guild.getId()))
				.onError(err -> log.warn("Could not load opted-in members of guild {}: {}", guild.getId(), err.getMessage()));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	void on(EnrollmentChanged e) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(e.guildId());
		if (guild == null) {
			return;
		}
		if (e.active()) {
			guild.retrieveMemberById(e.userId()).queue(m -> { }, err -> log.debug("Member {} not loaded: {}", e.userId(), err.getMessage()));
		}
		else {
			guild.unloadMember(e.userId());
		}
	}
}
