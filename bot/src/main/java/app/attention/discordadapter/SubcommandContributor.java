package app.attention.discordadapter;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

/**
 * Adds a subcommand to a command owned by another module (e.g. {@code /attention inbox} from the inbox module),
 * so related features share one command without the modules depending on each other.
 */
public interface SubcommandContributor {

	/** Name of the top-level command to extend, e.g. "attention". */
	String command();

	SubcommandData definition();

	void handle(SlashCommandInteractionEvent event);
}
