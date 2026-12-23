package app.attention.rules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import app.attention.discordadapter.ComponentHandler;
import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.SubcommandContributor;
import app.attention.discordadapter.UserError;
import app.attention.enrollment.EnrollmentService;
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import app.attention.profile.TopicCatalog;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.springframework.stereotype.Component;

/**
 * {@code /attention rules} (P62): a member's own alert criteria, beyond the fixed lists. Add a rule in a form, describe
 * it in words and confirm the draft, or delete one. All replies are ephemeral; nothing changes until the member saves.
 */
@Component
class RulesCommands implements SubcommandContributor, ComponentHandler {

	private final ProfileService profiles;
	private final EnrollmentService enrollments;
	private final TopicCatalog topics;
	private final RuleDraftService ruleDrafts;
	private final RuleDrafts drafts;

	RulesCommands(ProfileService profiles, EnrollmentService enrollments, TopicCatalog topics, RuleDraftService ruleDrafts, RuleDrafts drafts) {
		this.profiles = profiles;
		this.enrollments = enrollments;
		this.topics = topics;
		this.ruleDrafts = ruleDrafts;
		this.drafts = drafts;
	}

	@Override
	public String command() {
		return "attention";
	}

	@Override
	public SubcommandData definition() {
		return new SubcommandData("rules", "Your own alert rules: words, topics, kinds of message and channels together");
	}

	@Override
	public String prefix() {
		return RuleForm.PREFIX;
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		event.reply(overview(g, u)).setEphemeral(true).queue();
	}

	net.dv8tion.jda.api.utils.messages.MessageCreateData overview(long g, long u) {
		List<CustomRule> rules = profiles.rules(g, u);
		StringBuilder text = new StringBuilder("**Your alert rules**\n");
		if (rules.isEmpty()) {
			text.append("None yet. A rule combines words, topics, kinds of message and channels, e.g. *“deploy failed” or “build failed” in #qa-alerts → notify me right away*.\n");
		}
		for (int i = 0; i < rules.size(); i++) {
			text.append(i + 1).append(". ").append(rules.get(i).describe()).append('\n');
		}
		text.append("\nTip: right-click any message → **Apps → ").append(AlertLikeThisCommand.NAME).append("** to start a rule from an example.");
		List<ActionRow> rows = new ArrayList<>();
		rows.add(ActionRow.of(Button.primary(CustomId.of(RuleForm.PREFIX, "add"), "Add a rule"),
				Button.secondary(CustomId.of(RuleForm.PREFIX, "describe"), "Describe in words…")));
		if (!rules.isEmpty()) {
			rows.add(ActionRow.of(StringSelectMenu.create(CustomId.of(RuleForm.PREFIX, "delete"))
					.setPlaceholder("Delete a rule…")
					.addOptions(rules.stream().map(r -> SelectOption.of(cut(r.name(), 100), r.id().toString())
							.withDescription(cut(r.describe().replaceAll("<#\\d+>", "#channel"), 100))).toList())
					.setRequiredRange(1, 1).build()));
		}
		return new MessageCreateBuilder().setContent(text.toString()).setComponents(rows).build();
	}

	@Override
	public void onButton(ButtonInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		switch (id.action()) {
			case "add" -> event.replyModal(RuleForm.modal("new", empty(), topicOptions(g))).queue();
			case "describe" -> event.replyModal(describeModal()).queue();
			case "edit" -> event.replyModal(RuleForm.modal(id.arg(0), draft(id.arg(0), g, u), topicOptions(g))).queue();
			case "save" -> {
				CustomRule d = draft(id.arg(0), g, u);
				List<String> warnings = profiles.conflicts(g, u, d, d.channels());            // DEV-14
				CustomRule saved = profiles.addRule(g, u, d, choices(event.getGuild(), event.getMember(), d.channels()));
				drafts.remove(id.arg(0));
				event.editMessage(withWarnings("Saved: " + saved.describe(), warnings)).setComponents().queue();
			}
			case "cancel" -> {
				drafts.remove(id.arg(0));
				event.editMessage("Cancelled — nothing was saved.").setComponents().queue();
			}
			default -> throw new UserError("This button is no longer valid. Run `/attention rules` again.");
		}
	}

	@Override
	public void onStringSelect(StringSelectInteractionEvent event, CustomId id) {
		if (!"delete".equals(id.action())) {
			throw new UserError("This menu is no longer valid. Run `/attention rules` again.");
		}
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		boolean removed = profiles.removeRule(g, u, UUID.fromString(event.getValues().getFirst()));
		reply(event, removed ? "Deleted. Run `/attention rules` to see the rest." : "That rule was already gone.");
	}

	@Override
	public void onModal(ModalInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		switch (id.action()) {
			case "form" -> {
				RuleForm.Submitted s = RuleForm.parse(event);
				List<ProfileService.ChannelChoice> chosen = s.channels().stream()
						.map(c -> new ProfileService.ChannelChoice(c.getIdLong(), c.getAsMention(), event.getMember().hasAccess(c))).toList();
				List<String> warnings = profiles.conflicts(g, u, s.rule(),                      // DEV-14
						chosen.stream().map(ProfileService.ChannelChoice::id).collect(java.util.stream.Collectors.toSet()));
				CustomRule saved = profiles.addRule(g, u, s.rule(), chosen);
				if (!"new".equals(id.arg(0))) {
					drafts.remove(id.arg(0));
				}
				reply(event, withWarnings("Saved: " + saved.describe() + "\nSee all with `/attention rules`.", warnings));
			}
			case "describemodal" -> {
				String words = event.getValue("what").getAsString();
				if (ruleDrafts.aiAvailable(g)) {
					event.deferReply(true).queue();                      // the AI may take a few seconds; Discord wants an answer in 3
				}
				RuleDraftService.Draft draft;
				try {
					draft = ruleDrafts.draft(g, words, channelsByName(event.getGuild(), event.getMember()));
				}
				catch (UserError e) {
					throw new UserError("I couldn't find anything to match in that. Put the exact words in quotes, e.g. "
							+ "*alert me when someone says \"build failed\" in #qa*, or use **Add a rule**.");
				}
				String key = drafts.put(g, u, draft.rule());
				var reply = new MessageCreateBuilder()
						.setContent((draft.byAi() ? "Here's the rule I drafted with AI help (check it before saving):\n> "
								: "Here's the rule I understood:\n> ") + draft.rule().describe()
								+ withWarnings("", profiles.conflicts(g, u, draft.rule(), draft.rule().channels()))   // DEV-14
								+ "\nSave it as it is, or **Edit** to adjust it first.")
						.setComponents(ActionRow.of(Button.success(CustomId.of(RuleForm.PREFIX, "save", key), "Save"),
								Button.primary(CustomId.of(RuleForm.PREFIX, "edit", key), "Edit…"),
								Button.secondary(CustomId.of(RuleForm.PREFIX, "cancel", key), "Cancel")))
						.build();
				if (event.isAcknowledged()) {
					event.getHook().sendMessage(reply).setEphemeral(true).queue();
				}
				else {
					event.reply(reply).setEphemeral(true).queue();
				}
			}
			default -> throw new UserError("This form is no longer valid. Run `/attention rules` again.");
		}
	}

	static Modal describeModal() {
		return Modal.create(CustomId.of(RuleForm.PREFIX, "describemodal"), "Describe your alert")
				.addComponents(Label.of("What should I alert you about?", TextInput.create("what", TextInputStyle.PARAGRAPH)
						.setRequiredRange(5, 400)
						.setPlaceholder("e.g. alert me right away when prod is down or \"deploy failed\" in #qa-alerts").build()))
				.build();
	}

	/** Server topics first (they fit this server), then the built-in ones. */
	List<String> topicOptions(long guildId) {
		List<String> out = new ArrayList<>(topics.serverTopics(guildId).keySet());
		out.addAll(topics.defaultIds());
		return out;
	}

	private CustomRule draft(String key, long g, long u) {
		return drafts.get(key, g, u).orElseThrow(() -> new UserError("This draft expired. Run `/attention rules` again."));
	}

	/** V-RULE-04: channels in a rule must be ones the member can see now. */
	static List<ProfileService.ChannelChoice> choices(Guild guild, Member member, java.util.Set<Long> ids) {
		List<ProfileService.ChannelChoice> out = new ArrayList<>();
		for (long id : ids) {
			GuildChannel ch = guild.getGuildChannelById(id);
			out.add(ch == null ? new ProfileService.ChannelChoice(id, "<#" + id + ">", false)
					: new ProfileService.ChannelChoice(id, ch.getAsMention(), member.hasAccess(ch)));
		}
		return out;
	}

	/** Lowercase channel name → id, only channels this member can see (so a description can't reference hidden ones). */
	static Map<String, Long> channelsByName(Guild guild, Member member) {
		Map<String, Long> out = new HashMap<>();
		for (GuildChannel ch : guild.getChannels()) {
			if (RuleForm.CHANNEL_TYPES.contains(ch.getType()) && member.hasAccess(ch)) {
				out.put(ch.getName().toLowerCase(Locale.ROOT), ch.getIdLong());
			}
		}
		return out;
	}

	private static CustomRule empty() {
		return new CustomRule(null, "my rule", List.of(), false, java.util.Set.of(), java.util.Set.of(), java.util.Set.of(),
				CustomRule.Action.NOTIFY);
	}

	private static void reply(IReplyCallback event, String text) {
		event.reply(text).setEphemeral(true).queue();
	}

	private static String cut(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max - 1) + "…";
	}

	/** DEV-14: conflicts are said out loud, one per line, after the text (nothing added when there are none). */
	static String withWarnings(String text, List<String> warnings) {
		return warnings.isEmpty() ? text : text + "\n" + String.join("\n", warnings);
	}
}
