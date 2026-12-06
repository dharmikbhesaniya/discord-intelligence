package app.attention.discordadapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.junit.jupiter.api.Test;

class SubcommandMergeTests {

	@Test
	void contributedSubcommandsAreAddedToTheOwningCommand() {
		SlashCommandHandler attention = new SlashCommandHandler() {
			@Override public SlashCommandData definition() { return Commands.slash("attention", "x").addSubcommands(new SubcommandData("setup", "x")); }
			@Override public void handle(SlashCommandInteractionEvent event) { }
		};
		SubcommandContributor inbox = new SubcommandContributor() {
			@Override public String command() { return "attention"; }
			@Override public SubcommandData definition() { return new SubcommandData("inbox", "x"); }
			@Override public void handle(SlashCommandInteractionEvent event) { }
		};
		var router = new InteractionRouter(List.of(attention), List.of(), List.of(inbox));
		assertThat(router.definitionOf(attention).getSubcommands()).extracting(SubcommandData::getName).containsExactly("setup", "inbox");
	}
}
