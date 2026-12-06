package app.attention.inbox;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.attention.attention.DecisionQueries;
import app.attention.attention.DecisionView;
import app.attention.discordadapter.ComponentHandler;
import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.SubcommandContributor;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.springframework.stereotype.Component;

/** {@code /attention inbox} (F10) with paging. Ephemeral; every item re-checked on display (auth #3). */
@Component
class InboxCommands implements SubcommandContributor, ComponentHandler {

	static final String PREFIX = "inbox";

	private final InboxService inbox;
	private final EnrollmentService enrollments;

	InboxCommands(InboxService inbox, EnrollmentService enrollments) {
		this.inbox = inbox;
		this.enrollments = enrollments;
	}

	@Override
	public String command() {
		return "attention";
	}

	@Override
	public SubcommandData definition() {
		return new SubcommandData("inbox", "Your notifications from the last 7 days");
	}

	@Override
	public String prefix() {
		return PREFIX;
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		long g = event.getGuild().getIdLong(), u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		var view = render(g, u, 0);
		event.reply(new MessageCreateBuilder().setContent(view.text()).setComponents(view.rows()).build()).setEphemeral(true).queue();
	}

	@Override
	public void onButton(ButtonInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong(), u = event.getUser().getIdLong();
		var view = render(g, u, Math.max(0, Integer.parseInt(id.arg(0))));
		event.editMessage(new MessageEditBuilder().setContent(view.text()).setComponents(view.rows()).build()).queue();
	}

	record View(String text, List<ActionRow> rows) {
	}

	View render(long g, long u, int page) {
		var items = inbox.page(g, u, page);
		boolean more = inbox.page(g, u, page + 1).size() > 0;
		StringBuilder sb = new StringBuilder("**Your inbox** — last %d days, page %d\n".formatted(InboxService.DAYS, page + 1));
		if (items.isEmpty()) {
			sb.append(page == 0 ? "Nothing here yet." : "No more items.");
		}
		items.forEach(i -> sb.append(InboxService.line(i)).append('\n'));
		Button prev = Button.secondary(CustomId.of(PREFIX, "page", page - 1), "◀ Newer").withDisabled(page == 0);
		Button next = Button.secondary(CustomId.of(PREFIX, "page", page + 1), "Older ▶").withDisabled(!more);
		return new View(sb.toString().strip(), List.of(ActionRow.of(prev, next)));
	}
}

/** {@code /attention why <message link>}: explains this member's decision about a message. */
@Component
class WhyCommand implements SubcommandContributor {

	static final Pattern LINK = Pattern.compile("discord(?:app)?\\.com/channels/(\\d+)/(\\d+)/(\\d+)");

	private final DecisionQueries decisions;
	private final InboxService inbox;

	WhyCommand(DecisionQueries decisions, InboxService inbox) {
		this.decisions = decisions;
		this.inbox = inbox;
	}

	@Override
	public String command() {
		return "attention";
	}

	@Override
	public SubcommandData definition() {
		return new SubcommandData("why", "Why was (or wasn't) I notified about a message?")
				.addOption(OptionType.STRING, "message_link", "Right-click the message → Copy Message Link", true);
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		long messageId = messageId(event.getOption("message_link").getAsString());
		Optional<DecisionView> d = decisions.latestFor(event.getUser().getIdLong(), messageId)
				.filter(x -> x.guildId() == event.getGuild().getIdLong())
				.filter(x -> inbox.visibleItem(x).isPresent());                   // auth #3: never explain what you can't see
		event.reply(d.map(Explanations::explain).orElse(
				"I have no decision about that message for you. Either it didn't match your settings, it was in a channel the bot doesn't read, or it's older than your server's retention."))
				.setEphemeral(true).queue();
	}

	static long messageId(String link) {
		Matcher m = LINK.matcher(link == null ? "" : link);
		if (!m.find()) {
			throw new UserError("That doesn't look like a message link. Right-click a message → **Copy Message Link**.");
		}
		return Long.parseLong(m.group(3));
	}
}
