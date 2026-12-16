package app.attention.rules;

import java.util.List;
import java.util.Map;

import app.attention.discordadapter.SubcommandContributor;
import app.attention.discordadapter.UserError;
import app.attention.profile.TopicCatalog;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.springframework.stereotype.Component;

/**
 * {@code /admin topics} (P63): topics that fit this server (e.g. qa, prod, payments) with the words that mean them. They
 * appear in every member's topic list and rules. Manage Server is checked live on every use.
 */
@Component
class ServerTopicsCommand implements SubcommandContributor {

	@Override
	public String command() {
		return "admin";
	}

	private final TopicCatalog topics;

	ServerTopicsCommand(TopicCatalog topics) {
		this.topics = topics;
	}

	@Override
	public SubcommandData definition() {
		return new SubcommandData("topics", "Add or remove topics that fit this server (e.g. qa, prod, payments)")
				.addOptions(new OptionData(OptionType.STRING, "action", "What to do", true)
								.addChoice("list", "list").addChoice("add or update", "add").addChoice("remove", "remove"),
						new OptionData(OptionType.STRING, "name", "Topic name, e.g. qa or prod-env", false).setMaxLength(32),
						new OptionData(OptionType.STRING, "words", "Words that mean this topic, comma-separated (e.g. staging, test env)", false)
								.setMaxLength(800));
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		if (event.getMember() == null || !event.getMember().hasPermission(Permission.MANAGE_SERVER)) {
			throw new UserError("You need the **Manage Server** permission to use this command.");
		}
		long g = event.getGuild().getIdLong();
		long actor = event.getUser().getIdLong();
		String name = str(event.getOption("name"));
		String reply = switch (str(event.getOption("action"))) {
			case "add" -> {
				List<String> terms = topics.put(g, actor, require(name), str(event.getOption("words")));
				yield "Topic **" + name.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "-") + "** saved, matching: "
						+ String.join(", ", terms) + ".\nMembers can now pick it in `/attention topics` and in their rules.";
			}
			case "remove" -> topics.remove(g, actor, require(name))
					? "Removed. It was also taken out of members' topics and rules in this server." : "No server topic with that name.";
			default -> list(g);
		};
		event.reply(reply).setEphemeral(true).queue();
	}

	private String list(long g) {
		Map<String, List<String>> server = topics.serverTopics(g);
		if (server.isEmpty()) {
			return "This server has no topics of its own yet. Add one with `/admin topics action:add or update name:qa words:staging, test env`.";
		}
		StringBuilder sb = new StringBuilder("**Server topics**\n");
		server.forEach((id, terms) -> sb.append("• **").append(id).append("** — ").append(String.join(", ", terms)).append('\n'));
		return sb.toString();
	}

	private static String require(String name) {
		if (name == null || name.isBlank()) {
			throw new UserError("Give the topic a `name`.");
		}
		return name;
	}

	private static String str(OptionMapping o) {
		return o == null ? "" : o.getAsString();
	}
}
