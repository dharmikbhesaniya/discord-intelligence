package app.attention.events;

import app.attention.discordadapter.MessageCommandHandler;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.springframework.stereotype.Component;

/**
 * "Apps → Track this" on any message (F16, blueprint §4.3). Hands the bot that message's text deliberately, so members
 * who need it are told — the way the bot works in limited mode, and a way to re-check a message in full mode.
 * Opted-in members only; all ingestion checks still apply (included channel, bot access, bots ignored).
 */
@Component
class TrackThisCommand implements MessageCommandHandler {

	static final String NAME = "Track this";

	private final IngestService ingest;
	private final EventJournal journal;
	private final EnrollmentService enrollments;

	TrackThisCommand(IngestService ingest, EventJournal journal, EnrollmentService enrollments) {
		this.ingest = ingest;
		this.journal = journal;
		this.enrollments = enrollments;
	}

	@Override
	public CommandData definition() {
		return Commands.message(NAME).setContexts(InteractionContextType.GUILD);
	}

	@Override
	public void handle(MessageContextInteractionEvent event) {
		var member = enrollments.find(event.getGuild().getIdLong(), event.getUser().getIdLong())
				.filter(e -> e.status() == Enrollment.Status.OPTED_IN);
		if (member.isEmpty()) {
			throw new UserError("Opt in with `/attention setup` first.");
		}
		var target = event.getTarget();
		event.reply(track(MessageMapper.from(target, IncomingMessage.Origin.LIVE), MessageMapper.botCanView(target), MessageMapper.isPrivate(target)))
				.setEphemeral(true).queue();
	}

	/** Testable core: ingest the message (or its text, if it was journaled without text in limited mode). */
	String track(IncomingMessage m, boolean botCanView) {
		return track(m, botCanView, true);
	}

	String track(IncomingMessage m, boolean botCanView, boolean privateChannel) {
		if (m.content() == null || m.content().isBlank()) {
			return "That message has no text I can use.";
		}
		if (journal.hasText(m.messageId())) {
			return "Already tracked — members who need it have been considered.";
		}
		IngestGate.Verdict v = journal.exists(m.messageId()) ? ingest.onEdit(m, botCanView, privateChannel) : ingest.onCreate(m, botCanView, privateChannel);
		return switch (v) {
			case STORE, METADATA_ONLY -> "Thanks — I'll let members who need this know.";
			case DROP_CHANNEL_NOT_INCLUDED -> "The bot doesn't read this channel. An admin can add it with `/admin setup`.";
			case DROP_GUILD_INACTIVE -> "The bot is turned off in this server.";
			case DROP_BOT -> "Messages from bots aren't tracked.";
			case DROP_SYSTEM_MESSAGE -> "System messages aren't tracked.";
			case DROP_BOT_CANNOT_VIEW -> "The bot can't see this channel.";
		};
	}
}
