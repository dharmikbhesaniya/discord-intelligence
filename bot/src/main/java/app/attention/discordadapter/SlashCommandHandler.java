package app.attention.discordadapter;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

/**
 * A top-level slash command owned by a module. The adapter registers every handler's
 * definition in each guild and routes interactions to it by command name.
 * Handlers must acknowledge the interaction within 3 seconds (V-INT-01).
 */
public interface SlashCommandHandler {

	SlashCommandData definition();

	void handle(SlashCommandInteractionEvent event);

	default String name() {
		return definition().getName();
	}
}
