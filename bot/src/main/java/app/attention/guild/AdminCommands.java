package app.attention.guild;

import java.lang.management.ManagementFactory;
import java.time.Duration;

import app.attention.discordadapter.SlashCommandHandler;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.springframework.stereotype.Component;

/** /admin commands for server managers. M1: status only. */
@Component
class AdminCommands implements SlashCommandHandler {

	static final String NO_PERMISSION = "You need the **Manage Server** permission to use this command.";

	@Override
	public SlashCommandData definition() {
		return Commands.slash("admin", "Attention Bot server settings")
				.addSubcommands(new SubcommandData("status", "Show the bot's health for this server"))
				.setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER))
				.setContexts(InteractionContextType.GUILD);
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		// V-CFG-01: check live, not only via the command's default permissions (admins can change those).
		if (!canManage(event.getMember())) {
			event.reply(NO_PERMISSION).setEphemeral(true).queue();
			return;
		}
		if (!"status".equals(event.getSubcommandName())) {
			event.reply("Unknown subcommand.").setEphemeral(true).queue();
			return;
		}
		StatusReport report = new StatusReport(version(), event.getJDA().getGatewayPing(),
				event.getJDA().getGuildCache().size(), Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime()),
				event.getGuild() == null ? "-" : event.getGuild().getName());
		// V-INT-01 / V-INT-04: answered immediately (no I/O), visible only to the caller.
		event.reply(report.format()).setEphemeral(true).queue();
	}

	static boolean canManage(Member member) {
		return member != null && member.hasPermission(Permission.MANAGE_SERVER);
	}

	private static String version() {
		String v = AdminCommands.class.getPackage().getImplementationVersion();
		return v == null ? "dev" : v;
	}
}
