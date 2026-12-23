package app.attention.inbox;

import java.util.HashSet;
import java.util.Set;

import app.attention.attention.DecisionQueries;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentChanged;
import app.attention.enrollment.EnrollmentService;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DEV-29: a member's saved inbox items. Only a reference (server, message, when) is stored, never text; the item is shown only
 * while the member can open the message and the bot still has it (see {@link InboxService#everywhere}).
 */
@Service
public class SavedItems {

	public static final int MAX_PER_SERVER = 500;

	private final JdbcClient jdbc;
	private final EnrollmentService enrollments;
	private final DecisionQueries decisions;
	private final InboxService inbox;

	SavedItems(JdbcClient jdbc, EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox) {
		this.jdbc = jdbc;
		this.enrollments = enrollments;
		this.decisions = decisions;
		this.inbox = inbox;
	}

	/** Only one of the member's own items that they can open now. */
	@Transactional
	public void save(long userId, long guildId, long messageId) {
		enrollments.requireEnrolled(guildId, userId);
		if (decisions.latestFor(userId, messageId).filter(d -> d.guildId() == guildId).flatMap(inbox::visibleItem).isEmpty()) {
			throw new UserError("That message isn't available to you.");
		}
		long count = jdbc.sql("select count(*) from saved_item where guild_id = ? and user_id = ?").params(guildId, userId)
				.query(Long.class).single();
		if (count >= MAX_PER_SERVER) {
			throw new UserError("You can save at most " + MAX_PER_SERVER + " items per server.");
		}
		jdbc.sql("insert into saved_item (guild_id, user_id, message_id) values (?, ?, ?) on conflict do nothing")
				.params(guildId, userId, messageId).update();
	}

	@Transactional
	public boolean unsave(long userId, long guildId, long messageId) {
		return jdbc.sql("delete from saved_item where guild_id = ? and user_id = ? and message_id = ?").params(guildId, userId, messageId)
				.update() > 0;
	}

	/** "guildId:messageId" of everything the member saved. */
	public Set<String> keys(long userId) {
		return new HashSet<>(jdbc.sql("select guild_id || ':' || message_id from saved_item where user_id = ?").param(userId)
				.query(String.class).list());
	}

	/** Source-based retention: a saved item whose message the bot no longer has is deleted. */
	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT15M")
	void purgeGone() {
		jdbc.sql("delete from saved_item s where not exists (select 1 from source_event e where e.message_id = s.message_id and e.op <> 'DELETE')")
				.update();
	}

	/** V-PRIV-03: /attention forget removes the member's saved items in that server. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			jdbc.sql("delete from saved_item where guild_id = ? and user_id = ?").params(e.guildId(), e.userId()).update();
		}
	}
}
