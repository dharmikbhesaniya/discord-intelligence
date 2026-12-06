package app.attention.discordadapter;

import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;

/** A right-click message command ("Apps → Track this"). Discord includes the full message, even in limited mode. */
public interface MessageCommandHandler {

	CommandData definition();

	void handle(MessageContextInteractionEvent event);

	default String name() {
		return definition().getName();
	}
}
