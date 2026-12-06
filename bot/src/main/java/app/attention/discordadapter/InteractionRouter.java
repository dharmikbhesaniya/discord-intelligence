package app.attention.discordadapter;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Registers slash commands per guild (guild commands update instantly, unlike global ones)
 * and routes slash commands, buttons, select menus and modals to the owning module.
 * {@link UserError}s become a private message; anything else is logged and answered generically.
 */
@Component
class InteractionRouter extends ListenerAdapter {

	private static final Logger log = LoggerFactory.getLogger(InteractionRouter.class);

	private final List<SlashCommandHandler> commands;
	private final Map<String, SlashCommandHandler> commandsByName;
	private final Map<String, ComponentHandler> componentsByPrefix;
	private final Map<String, SubcommandContributor> contributed;     // "command/subcommand" → contributor

	private final Map<String, MessageCommandHandler> messageCommands;

	InteractionRouter(List<SlashCommandHandler> commands, List<ComponentHandler> components, List<SubcommandContributor> contributors) {
		this(commands, components, contributors, List.of());
	}

	@org.springframework.beans.factory.annotation.Autowired
	InteractionRouter(List<SlashCommandHandler> commands, List<ComponentHandler> components, List<SubcommandContributor> contributors,
			List<MessageCommandHandler> messageCommands) {
		this.messageCommands = messageCommands.stream().collect(Collectors.toMap(MessageCommandHandler::name, Function.identity()));
		this.commands = commands;
		this.commandsByName = commands.stream().collect(Collectors.toMap(SlashCommandHandler::name, Function.identity()));
		this.componentsByPrefix = components.stream().collect(Collectors.toMap(ComponentHandler::prefix, Function.identity()));
		this.contributed = contributors.stream()
				.collect(Collectors.toMap(c -> c.command() + "/" + c.definition().getName(), Function.identity()));
	}

	/** A command's definition including subcommands contributed by other modules. */
	net.dv8tion.jda.api.interactions.commands.build.SlashCommandData definitionOf(SlashCommandHandler h) {
		var def = h.definition();
		contributed.values().stream().filter(c -> c.command().equals(h.name())).forEach(c -> def.addSubcommands(c.definition()));
		return def;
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
				.addCommands(java.util.stream.Stream.concat(commands.stream().map(this::definitionOf),
						messageCommands.values().stream().map(MessageCommandHandler::definition)).toList())
				.queue(ok -> log.info("Registered {} command(s) in guild {}", ok.size(), guild.getId()),
						err -> log.warn("Command registration failed in guild {}: {}", guild.getId(), err.getMessage()));
	}

	@Override
	public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
		SlashCommandHandler handler = commandsByName.get(event.getName());
		if (handler == null) {
			event.reply("Unknown command.").setEphemeral(true).queue();
			return;
		}
		SubcommandContributor contributor = contributed.get(event.getName() + "/" + event.getSubcommandName());
		run(event, "/" + event.getFullCommandName(), () -> {
			if (contributor != null) {
				contributor.handle(event);
			}
			else {
				handler.handle(event);
			}
		});
	}

	@Override
	public void onMessageContextInteraction(net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent event) {
		MessageCommandHandler handler = messageCommands.get(event.getName());
		if (handler == null) {
			event.reply("Unknown command.").setEphemeral(true).queue();
			return;
		}
		run(event, "message command " + event.getName(), () -> handler.handle(event));
	}

	@Override
	public void onButtonInteraction(ButtonInteractionEvent event) {
		dispatch(event, event.getComponentId(), (h, id) -> h.onButton(event, id));
	}

	@Override
	public void onStringSelectInteraction(StringSelectInteractionEvent event) {
		dispatch(event, event.getComponentId(), (h, id) -> h.onStringSelect(event, id));
	}

	@Override
	public void onEntitySelectInteraction(EntitySelectInteractionEvent event) {
		dispatch(event, event.getComponentId(), (h, id) -> h.onEntitySelect(event, id));
	}

	@Override
	public void onModalInteraction(ModalInteractionEvent event) {
		dispatch(event, event.getModalId(), (h, id) -> h.onModal(event, id));
	}

	private void dispatch(IReplyCallback event, String rawId, java.util.function.BiConsumer<ComponentHandler, CustomId> call) {
		CustomId id;
		try {
			id = CustomId.parse(rawId);
		}
		catch (IllegalArgumentException e) {
			event.reply("This menu is no longer valid. Please run the command again.").setEphemeral(true).queue();
			return;
		}
		ComponentHandler handler = componentsByPrefix.get(id.prefix());
		if (handler == null) {
			event.reply("This menu is no longer valid. Please run the command again.").setEphemeral(true).queue();
			return;
		}
		run(event, id.toString(), () -> call.accept(handler, id));
	}

	private void run(IReplyCallback event, String what, Runnable action) {
		try {
			action.run();
		}
		catch (UserError e) {
			replyPrivately(event, e.getMessage());
		}
		catch (RuntimeException e) {
			log.error("Interaction {} failed in guild {}", what, event.getGuild() == null ? "-" : event.getGuild().getId(), e);
			replyPrivately(event, "Something went wrong. Please try again.");
		}
	}

	private static void replyPrivately(IReplyCallback event, String message) {
		if (event.isAcknowledged()) {
			event.getHook().sendMessage(message).setEphemeral(true).queue();
		}
		else {
			event.reply(message).setEphemeral(true).queue();
		}
	}
}
