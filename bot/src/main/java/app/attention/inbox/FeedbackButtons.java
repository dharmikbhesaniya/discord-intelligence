package app.attention.inbox;

import java.util.Arrays;
import java.util.Optional;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.delivery.FeedbackIds;
import app.attention.discordadapter.ComponentHandler;
import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.UserError;
import app.attention.events.ComponentSigner;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.springframework.stereotype.Component;

/**
 * Buttons on notification DMs: Useful, Not useful (→ reason → suggested change → Apply), Why?.
 * Every click verifies the signature and that the clicker is the member the decision belongs to (V-DLV-08, V-FB-01).
 */
@Component
class FeedbackButtons implements ComponentHandler {

	private final DecisionQueries decisions;
	private final FeedbackService feedback;
	private final InboxService inbox;
	private final ComponentSigner signer;

	FeedbackButtons(DecisionQueries decisions, FeedbackService feedback, InboxService inbox, ComponentSigner signer) {
		this.decisions = decisions;
		this.feedback = feedback;
		this.inbox = inbox;
		this.signer = signer;
	}

	@Override
	public String prefix() {
		return FeedbackIds.PREFIX;
	}

	@Override
	public void onButton(ButtonInteractionEvent event, CustomId id) {
		DecisionView d = verified(event, id);
		String action = id.action();
		if (action.equals("useful")) {
			feedback.record(d, true, null);
			reply(event, "Thanks — glad it helped.");
		}
		else if (action.equals("notuseful")) {
			StringSelectMenu reasons = StringSelectMenu.create(FeedbackIds.of("reason", d.decisionId().toString(), d.userId(), signer))
					.setPlaceholder("What was wrong?")
					.addOptions(Arrays.stream(FeedbackService.Reason.values()).map(r -> SelectOption.of(r.label, r.name())).toList())
					.build();
			event.reply(new MessageCreateBuilder().setContent("Sorry about that. What was wrong?").setComponents(ActionRow.of(reasons)).build())
					.setEphemeral(true).queue();
		}
		else if (action.equals("why")) {
			reply(event, inbox.explainable(d) ? inbox.explain(d) : "That message is no longer available to you.");
		}
		else if (action.startsWith("apply_")) {
			FeedbackService.Reason reason = FeedbackService.Reason.valueOf(action.substring("apply_".length()));
			Optional<String> applied = feedback.apply(d, reason);
			if (applied.isEmpty()) {
				reply(event, "Nothing to change.");
			}
			else {                                                             // DEV-15: one click to take it back
				event.reply(new MessageCreateBuilder()
						.setContent("Done: " + applied.get() + ". You can change it any time with `/attention`, or undo it here.")
						.setComponents(ActionRow.of(Button.secondary(FeedbackIds.of("undo", d.decisionId().toString(), d.userId(), signer), "Undo")))
						.build()).setEphemeral(true).queue();
			}
		}
		else if (action.equals("undo")) {
			reply(event, feedback.undo(d).map(u -> "Undone: " + u + ".").orElse("Nothing to undo."));
		}
		else {
			throw new UserError("This button is no longer valid.");
		}
	}

	@Override
	public void onStringSelect(StringSelectInteractionEvent event, CustomId id) {
		DecisionView d = verified(event, id);
		FeedbackService.Reason reason = FeedbackService.Reason.valueOf(event.getValues().get(0));
		feedback.record(d, false, reason);
		Optional<FeedbackService.Suggestion> s = feedback.suggest(d, reason);
		if (s.isEmpty()) {
			reply(event, "Thanks — noted. Nothing was changed.");
			return;
		}
		String applyAction = "apply_" + reason.name();
		event.reply(new MessageCreateBuilder()
				.setContent("Thanks. Want me to change your settings? Suggestion: " + s.get().description() + ".")
				.setComponents(ActionRow.of(Button.primary(FeedbackIds.of(applyAction, d.decisionId().toString(), d.userId(), signer), "Apply")))
				.build()).setEphemeral(true).queue();
	}

	private DecisionView verified(IReplyCallback event, CustomId id) {
		String decisionId = id.arg(0);
		long clicker = event.getUser().getIdLong();
		if (!signer.verify(id.action(), decisionId, clicker, id.arg(1))) {
			throw new UserError("This button isn't for you, or it's no longer valid.");
		}
		return decisions.byId(java.util.UUID.fromString(decisionId)).filter(d -> d.userId() == clicker)
				.orElseThrow(() -> new UserError("This notification no longer exists (it may have expired or been deleted)."));
	}

	private static void reply(IReplyCallback event, String text) {
		event.reply(text).setEphemeral(true).queue();
	}
}
