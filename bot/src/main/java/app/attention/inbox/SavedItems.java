package app.attention.inbox;

import java.util.Set;
import java.util.stream.Collectors;

import app.attention.attention.DecisionQueries;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentChanged;
import app.attention.enrollment.EnrollmentService;
import org.springframework.context.event.EventListener;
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

	private final SavedItemRepository repo;
	private final EnrollmentService enrollments;
	private final DecisionQueries decisions;
	private final InboxService inbox;

	SavedItems(SavedItemRepository repo, EnrollmentService enrollments, DecisionQueries decisions, InboxService inbox) {
		this.repo = repo;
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
		if (repo.countByGuildIdAndUserId(guildId, userId) >= MAX_PER_SERVER) {
			throw new UserError("You can save at most " + MAX_PER_SERVER + " items per server.");
		}
		repo.insertIfAbsent(guildId, userId, messageId);
	}

	@Transactional
	public boolean unsave(long userId, long guildId, long messageId) {
		return repo.deleteItem(guildId, userId, messageId) > 0;
	}

	/** "guildId:messageId" of everything the member saved. */
	public Set<String> keys(long userId) {
		return repo.findByUserId(userId).stream().map(s -> s.getGuildId() + ":" + s.getMessageId()).collect(Collectors.toSet());
	}

	/** Source-based retention: a saved item whose message the bot no longer has is deleted. */
	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT15M")
	void purgeGone() {
		repo.deleteWhereMessageGone();
	}

	/** V-PRIV-03: /attention forget removes the member's saved items in that server. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			repo.deleteMember(e.guildId(), e.userId());
		}
	}
}
