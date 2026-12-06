package app.attention.discordadapter;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Registers slash commands per guild (guild commands update instantly, unlike global ones)
 * and routes slash interactions to the owning module.
 */
@Component
class InteractionRouter extends ListenerAdapter {

	private static final Logger log = LoggerFactory.getLogger(InteractionRouter.class);

	private final List<SlashCommandHandler> handlers;
	private final Map<String, SlashCommandHandler> byName;

	InteractionRouter(List<SlashCommandHandler> handlers) {
		this.handlers = handlers;
		this.byName = handlers.stream().collect(Collectors.toMap(SlashCommandHandler::name, Function.identity()));
	}

	@Override
	public void onGuildReady(GuildReadyEvent event) {
		register(event.getGuild());
	}

	@Override
	public void onGuildJoin(GuildJoinEvent event) {
		register(event.getGuild());
	}

	private void register(Guild guild) {
		guild.updateCommands()
				.addCommands(handlers.stream().map(SlashCommandHandler::definition).toList())
				.queue(ok -> log.info("Registered {} command(s) in guild {}", ok.size(), guild.getId()),
						err -> log.warn("Command registration failed in guild {}: {}", guild.getId(), err.getMessage()));
	}

	@Override
	public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
		SlashCommandHandler handler = byName.get(event.getName());
		if (handler == null) {
			event.reply("Unknown command.").setEphemeral(true).queue();
			return;
		}
		try {
			handler.handle(event);
		}
		catch (RuntimeException e) {
			log.error("Command /{} failed in guild {}", event.getName(), event.getGuild() == null ? "-" : event.getGuild().getId(), e);
			if (!event.isAcknowledged()) {
				event.reply("Something went wrong. Please try again.").setEphemeral(true).queue();
			}
		}
	}
}
