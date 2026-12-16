package app.attention.rules;

import app.attention.discordadapter.MessageCommandHandler;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.profile.CustomRule;
import app.attention.profile.TopicCatalog;
import app.attention.understanding.Understanding;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.springframework.stereotype.Component;

/**
 * Right-click a message → Apps → "Alert me like this" (P62). Proposes a rule from the example (its kind of message,
 * topics, distinctive words and channel) in the rule form; the member edits and saves it. The example's text is used
 * only to fill the form and is not stored.
 */
@Component
class AlertLikeThisCommand implements MessageCommandHandler {

	static final String NAME = "Alert me like this";

	private final EnrollmentService enrollments;
	private final Understanding understanding;
	private final RuleProposer proposer;
	private final RuleDrafts drafts;
	private final RulesCommands rules;

	AlertLikeThisCommand(EnrollmentService enrollments, Understanding understanding, TopicCatalog topics, RuleDrafts drafts,
			RulesCommands rules) {
		this.enrollments = enrollments;
		this.understanding = understanding;
		this.proposer = new RuleProposer(topics);
		this.drafts = drafts;
		this.rules = rules;
	}

	@Override
	public CommandData definition() {
		return Commands.message(NAME).setContexts(InteractionContextType.GUILD);
	}

	@Override
	public void handle(MessageContextInteractionEvent event) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		Message target = event.getTarget();
		String text = target.getContentRaw();
		if (text == null || text.isBlank()) {
			throw new UserError("That message has no text I can learn from.");
		}
		long channelId = target.getChannel().getType().isThread()
				? target.getChannel().asThreadChannel().getParentChannel().getIdLong() : target.getChannel().getIdLong();
		CustomRule draft = proposer.fromMessage(g, text, channelId,
				understanding.rulesOnly(text, !target.getMentions().getUsers().isEmpty()));
		String key = drafts.put(g, u, draft);
		event.replyModal(RuleForm.modal(key, draft, rules.topicOptions(g))).queue();
	}
}
