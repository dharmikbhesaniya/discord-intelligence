package app.attention.guild;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import app.attention.discordadapter.ComponentHandler;
import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.SlashCommandHandler;
import app.attention.discordadapter.UserError;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** /admin status and /admin setup (F2). All replies are ephemeral; every action re-checks Manage Server. */
@Component
class AdminCommands implements SlashCommandHandler, ComponentHandler {

	static final String NO_PERMISSION = "You need the **Manage Server** permission to use this command.";
	static final String PREFIX = "adm";
	/** V-CFG-02: channel types that can be message sources. */
	static final Set<ChannelType> SOURCE_TYPES = EnumSet.of(ChannelType.TEXT, ChannelType.NEWS, ChannelType.FORUM, ChannelType.MEDIA);

	/** The AI notice, naming only the models this bot is set up with, so admins know whose terms to check (P69). */
	static String notice(boolean jev, String writerName) {
		StringBuilder b = new StringBuilder("""
				**Turn on AI help for this server?**
				The bot always runs on its own rules. AI is asked only where the rules are unsure, with daily limits on every call.""");
		if (jev) {
			b.append("\n• **TypeSafe Jev** makes the judgment calls: what kind of message it is and how urgent (when the rules aren't sure), "
					+ "whether it's about a topic or kind of message members follow even without its exact words, and close calls — a message "
					+ "right at the line between a DM now and the daily digest.");
		}
		if (writerName != null) {
			b.append("\n• **").append(writerName).append("** only writes: a rule draft when a member describes an alert in their own words, "
					+ "and a one-line summary of long messages in DMs and the digest.");
		}
		b.append("\n• Sent: message text with mentions, emails and anything that looks like a secret removed (at most 1,000 characters)");
		if (jev) {
			b.append("; the names and example words of followed topics and kinds and, for close calls, why a member would hear about it "
					+ "(e.g. \"the topic payments\"), never who");
		}
		if (writerName != null) {
			b.append("; a member's own description when they ask for a draft");
		}
		b.append(".\n• Never sent: who wrote a message, who might be notified, member names or ids.");
		b.append(jev ? "\n• AI never decides who can see what. Jev can move a message that was already close to the DM line by one step, never "
				+ "past quiet hours, limits or a member's delivery mode, and never takes back an outage alert or a direct mention."
				: "\n• AI never decides who can see what or who is notified.");
		b.append(" Check the terms (data use and retention) of ").append(providers(jev, writerName))
				.append(" before enabling this for private channels.");
		return b.toString();
	}

	private static String providers(boolean jev, String writerName) {
		String writerVendor = writerName == null ? null : writerName.substring(writerName.indexOf('(') + 1, writerName.indexOf(')'));
		return jev && writerVendor != null ? "TypeSafe and " + writerVendor : jev ? "TypeSafe" : writerVendor == null ? "the provider" : writerVendor;
	}



	private final GuildService guilds;
	private final ObjectProvider<OptedInCounter> optedIn;
	/** DEV-17: whether each configured AI service really works; null when the AI module isn't there. */
	private AiStatusSource aiStatus;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	void aiStatus(AiStatusSource aiStatus) {
		this.aiStatus = aiStatus;
	}
	private final boolean modelAvailable;
	private final String modelNotice;
	private final boolean limitedMode;

	AdminCommands(GuildService guilds, ObjectProvider<OptedInCounter> optedIn,
			@org.springframework.beans.factory.annotation.Value("${attention.discord.message-content-intent:true}") boolean contentIntent,
			@org.springframework.beans.factory.annotation.Value("${attention.model.decision:auto}") String decision,
			@org.springframework.beans.factory.annotation.Value("${attention.model.writer:auto}") String writer,
			@org.springframework.beans.factory.annotation.Value("${attention.model.jev.api-key:}") String jevKey,
			@org.springframework.beans.factory.annotation.Value("${attention.model.claude.api-key:}") String claudeKey,
			@org.springframework.beans.factory.annotation.Value("${attention.model.openai.api-key:}") String openAiKey) {
		this.limitedMode = !contentIntent;
		this.guilds = guilds;
		this.optedIn = optedIn;
		this.modelAvailable = AiSetup.configured(decision, writer, jevKey, claudeKey, openAiKey);
		this.modelNotice = notice(AiSetup.jevOn(decision, jevKey), AiSetup.writerName(writer, claudeKey, openAiKey));
	}

	@Override
	public SlashCommandData definition() {
		return Commands.slash("admin", "Attention Bot server settings")
				.addSubcommands(new SubcommandData("status", "Show the bot's health for this server"),
						new SubcommandData("setup", "Turn the bot on or off and choose which channels it may read"),
						new SubcommandData("share", "Share urgent alerts from a channel with a role whose members can't open it")
								.addOptions(new net.dv8tion.jda.api.interactions.commands.build.OptionData(
												net.dv8tion.jda.api.interactions.commands.OptionType.STRING, "action", "What to do", true)
												.addChoice("list", "list").addChoice("add", "add").addChoice("remove", "remove"),
										new net.dv8tion.jda.api.interactions.commands.build.OptionData(
												net.dv8tion.jda.api.interactions.commands.OptionType.CHANNEL, "channel", "Channel whose urgent alerts are shared", false)
												.setChannelTypes(SOURCE_TYPES),
										new net.dv8tion.jda.api.interactions.commands.build.OptionData(
												net.dv8tion.jda.api.interactions.commands.OptionType.ROLE, "role", "Role whose members get the summary", false)))
				.setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER))
				.setContexts(InteractionContextType.GUILD);
	}

	@Override
	public String prefix() {
		return PREFIX;
	}

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		requireManager(event);
		long guildId = event.getGuild().getIdLong();
		switch (String.valueOf(event.getSubcommandName())) {
			case "status" -> event.reply(status(event, guilds.policy(guildId))).setEphemeral(true).queue();
			case "setup" -> event.reply(new MessageCreateBuilder().setContent(setupText(guilds.policy(guildId), modelAvailable))
					.setComponents(setupRows(guilds.policy(guildId), modelAvailable)).build()).setEphemeral(true).queue();
			case "share" -> event.reply(share(event, guildId)).setEphemeral(true).queue();
			default -> throw new UserError("Unknown subcommand.");
		}
	}

	@Override
	public void onButton(ButtonInteractionEvent event, CustomId id) {
		requireManager(event);
		long guildId = event.getGuild().getIdLong();
		long actor = event.getUser().getIdLong();
		int version = Integer.parseInt(id.arg(0));
		GuildPolicy current = guilds.policy(guildId);
		GuildPolicy updated = switch (id.action()) {
			case "enabled" -> guilds.setIntelligenceEnabled(guildId, actor, version, !current.intelligenceEnabled());
			case "dm" -> guilds.setAllowDm(guildId, actor, version, !current.allowDm());
			case "scope" -> guilds.setAllChannels(guildId, actor, version, !current.allChannels());
			case "private" -> guilds.setExcludePrivate(guildId, actor, version, !current.excludePrivate());
			case "src-embeds", "src-files", "src-tags", "src-events", "src-age" -> {       // DEV-27, age-restricted channels
				GuildPolicy.Sources s = current.sources();
				yield guilds.setSources(guildId, actor, version, switch (id.action()) {
					case "src-embeds" -> new GuildPolicy.Sources(!s.embeds(), s.attachmentNames(), s.forumTags(), s.scheduledEvents(), s.ageRestricted());
					case "src-files" -> new GuildPolicy.Sources(s.embeds(), !s.attachmentNames(), s.forumTags(), s.scheduledEvents(), s.ageRestricted());
					case "src-tags" -> new GuildPolicy.Sources(s.embeds(), s.attachmentNames(), !s.forumTags(), s.scheduledEvents(), s.ageRestricted());
					case "src-events" -> new GuildPolicy.Sources(s.embeds(), s.attachmentNames(), s.forumTags(), !s.scheduledEvents(), s.ageRestricted());
					default -> new GuildPolicy.Sources(s.embeds(), s.attachmentNames(), s.forumTags(), s.scheduledEvents(), !s.ageRestricted());
				});
			}
			case "retention" -> {
				event.replyModal(retentionModal(current)).queue();
				yield null;
			}
			case "model" -> {
				if (!modelAvailable) {
					throw new UserError("No AI model is configured for this bot.");
				}
				if (current.allowModel()) {
					yield guilds.setAllowModel(guildId, actor, version, false);
				}
				// V-CFG-05: explain what leaves the bot, and require an explicit confirmation.
				event.reply(new MessageCreateBuilder().setContent(modelNotice)
						.setComponents(ActionRow.of(Button.danger(CustomId.of(PREFIX, "modelok", version), "I understand — turn it on"))).build())
						.setEphemeral(true).queue();
				yield null;
			}
			case "modelok" -> {
				guilds.setAllowModel(guildId, actor, version, true);
				event.editMessage("AI model is **on** for this server. Run `/admin setup` again to see the updated settings.").setComponents().queue();
				yield null;
			}
			default -> throw new UserError("This menu is no longer valid. Run `/admin setup` again.");
		};
		if (updated != null && !event.isAcknowledged()) {
			refresh(event, updated);
		}
	}

	@Override
	public void onEntitySelect(EntitySelectInteractionEvent event, CustomId id) {
		requireManager(event);
		if (!"channels".equals(id.action()) && !"skip".equals(id.action())) {
			throw new UserError("This menu is no longer valid. Run `/admin setup` again.");
		}
		Guild guild = event.getGuild();
		if ("skip".equals(id.action())) {
			// Skipping a channel needs no access check: the bot simply never reads it.
			Set<Long> skip = new LinkedHashSet<>();
			event.getMentions().getChannels().forEach(ch -> skip.add(ch.getIdLong()));
			refresh(event, guilds.setExcludedChannels(guild.getIdLong(), event.getUser().getIdLong(), Integer.parseInt(id.arg(0)), skip));
			return;
		}
		List<GuildChannel> chosen = event.getMentions().getChannels();
		Set<Long> ids = new LinkedHashSet<>();
		List<String> problems = new ArrayList<>();
		for (GuildChannel ch : chosen) {
			if (!SOURCE_TYPES.contains(ch.getType()) || ch.getGuild().getIdLong() != guild.getIdLong()) {
				problems.add(ch.getAsMention() + " is not a text, announcement or forum channel");
			}
			else if (!guild.getSelfMember().hasAccess(ch)) {
				problems.add("I can't see " + ch.getAsMention() + " — give the bot **View Channel** there first");
			}
			else {
				ids.add(ch.getIdLong());
			}
		}
		if (!problems.isEmpty()) {
			throw new UserError("Nothing was saved:\n- " + String.join("\n- ", problems));
		}
		refresh(event, guilds.setIncludedChannels(guild.getIdLong(), event.getUser().getIdLong(), Integer.parseInt(id.arg(0)), ids));
	}

	@Override
	public void onModal(ModalInteractionEvent event, CustomId id) {
		requireManager(event);
		if (!"retentionmodal".equals(id.action())) {
			throw new UserError("This form is no longer valid. Run `/admin setup` again.");
		}
		int days = parseInt(event.getValue("retention_days").getAsString(), "Retention days");
		int hours = parseInt(event.getValue("content_ttl_hours").getAsString(), "Message text hours");
		GuildPolicy updated = guilds.setRetention(event.getGuild().getIdLong(), event.getUser().getIdLong(),
				Integer.parseInt(id.arg(0)), days, hours);
		if (event.getMessage() != null) {
			event.editMessage(new MessageEditBuilder().setContent(setupText(updated)).setComponents(setupRows(updated)).build()).queue();
		}
		else {
			event.reply("Saved.").setEphemeral(true).queue();
		}
	}

	private void refresh(ButtonInteractionEvent event, GuildPolicy p) {
		event.editMessage(new MessageEditBuilder().setContent(setupText(p, modelAvailable)).setComponents(setupRows(p, modelAvailable)).build()).queue();
	}

	private void refresh(EntitySelectInteractionEvent event, GuildPolicy p) {
		event.editMessage(new MessageEditBuilder().setContent(setupText(p, modelAvailable)).setComponents(setupRows(p, modelAvailable)).build()).queue();
	}

	static String setupText(GuildPolicy p) {
		return setupText(p, false);
	}

	static String setupText(GuildPolicy p, boolean modelAvailable) {
		return base(p) + "\nExtra sources: " + sourcesSummary(p) + (modelAvailable ? "\nAI model for unclear messages: **" + (p.allowModel() ? "on" : "off") + "**" : "");
	}

	private static String base(GuildPolicy p) {
		return """
				**Attention Bot — server setup**
				Intelligence: **%s**
				Channels the bot may read: %s
				Direct-message notifications: **%s**
				Keep message text for **%d h**, other records for **%d days**

				Members still have to opt in themselves with `/attention setup`, and each member only hears about channels they can see. %s"""
				.formatted(p.intelligenceEnabled() ? "on" : "off", channelSummary(p, true), p.allowDm() ? "allowed" : "off",
						p.contentTtlHours(), p.retentionDays(),
						p.allChannels() ? "Use the menu below to skip channels the bot must never read."
								: "Private channels are only read if you select them here.");
	}

	/** DEV-27: which optional message sources the bot reads here (each off until an admin turns it on). */
	static String sourcesSummary(GuildPolicy p) {
		GuildPolicy.Sources s = p.sources();
		return "embed text **%s** · attachment names **%s** · forum tags **%s** · scheduled events **%s** · age-restricted channels **%s**"
				.formatted(onOff(s.embeds()), onOff(s.attachmentNames()), onOff(s.forumTags()), onOff(s.scheduledEvents()),
						onOff(s.ageRestricted()));
	}

	private static String onOff(boolean b) {
		return b ? "on" : "off";
	}

	/** "3 selected" or "all channels the bot can see, 2 skipped, private channels skipped". */
	static String channelSummary(GuildPolicy p, boolean bold) {
		String b = bold ? "**" : "";
		if (!p.allChannels()) {
			return b + p.includedChannels().size() + b + " selected" + (p.includedChannels().isEmpty() ? " (pick at least one below)" : "");
		}
		return b + "all" + b + " channels the bot can see" + (p.excludedChannels().isEmpty() ? "" : ", " + p.excludedChannels().size() + " skipped")
				+ (p.excludePrivate() ? ", private channels skipped" : ", including private channels");
	}

	static List<ActionRow> setupRows(GuildPolicy p) {
		return setupRows(p, false);
	}

	static List<ActionRow> setupRows(GuildPolicy p, boolean modelAvailable) {
		String v = String.valueOf(p.version());
		Button toggle = p.intelligenceEnabled()
				? Button.danger(CustomId.of(PREFIX, "enabled", v), "Turn intelligence off")
				: Button.success(CustomId.of(PREFIX, "enabled", v), "Turn intelligence on");
		Set<Long> listed = p.allChannels() ? p.excludedChannels() : p.includedChannels();
		EntitySelectMenu channels = EntitySelectMenu.create(CustomId.of(PREFIX, p.allChannels() ? "skip" : "channels", v),
						EntitySelectMenu.SelectTarget.CHANNEL)
				.setChannelTypes(SOURCE_TYPES)
				.setPlaceholder(p.allChannels() ? "Channels to skip (never read)" : "Channels the bot may read")
				.setRequiredRange(0, 25)
				.setDefaultValues(listed.stream().limit(25).map(EntitySelectMenu.DefaultValue::channel).toList())
				.build();
		List<Button> scope = new java.util.ArrayList<>(List.of(Button.secondary(CustomId.of(PREFIX, "scope", v),
				p.allChannels() ? "Read selected channels only" : "Read all channels")));
		if (p.allChannels()) {
			scope.add(Button.secondary(CustomId.of(PREFIX, "private", v),
					p.excludePrivate() ? "Also read private channels" : "Skip private channels"));
		}
		List<Button> buttons = new java.util.ArrayList<>(List.of(toggle,
				Button.secondary(CustomId.of(PREFIX, "dm", v), p.allowDm() ? "Turn DMs off" : "Turn DMs on"),
				Button.secondary(CustomId.of(PREFIX, "retention", v), "Retention…")));
		if (modelAvailable) {
			buttons.add(Button.secondary(CustomId.of(PREFIX, "model", v), p.allowModel() ? "Turn AI model off" : "AI model…"));
		}
		GuildPolicy.Sources s = p.sources();
		List<Button> sources = List.of(source("src-embeds", v, "Embed text", s.embeds()), source("src-files", v, "Attachment names", s.attachmentNames()),
				source("src-tags", v, "Forum tags", s.forumTags()), source("src-events", v, "Scheduled events", s.scheduledEvents()),
				source("src-age", v, "Age-restricted", s.ageRestricted()));
		return List.of(ActionRow.of(buttons), ActionRow.of(scope), ActionRow.of(channels), ActionRow.of(sources));
	}

	/** DEV-27: one toggle per optional source; green when on. */
	private static Button source(String action, String version, String label, boolean on) {
		String text = label + ": " + onOff(on);
		return on ? Button.success(CustomId.of(PREFIX, action, version), text) : Button.secondary(CustomId.of(PREFIX, action, version), text);
	}

	static Modal retentionModal(GuildPolicy p) {
		return Modal.create(CustomId.of(PREFIX, "retentionmodal", p.version()), "Data retention")
				.addComponents(
						Label.of("Keep message text (hours, 0–72)", TextInput.create("content_ttl_hours", TextInputStyle.SHORT)
								.setValue(String.valueOf(p.contentTtlHours())).setRequiredRange(1, 2).build()),
						Label.of("Keep other records (days, 0–365)", TextInput.create("retention_days", TextInputStyle.SHORT)
								.setValue(String.valueOf(p.retentionDays())).setRequiredRange(1, 3).build()))
				.build();
	}

	private String status(SlashCommandInteractionEvent event, GuildPolicy p) {
		OptedInCounter counter = optedIn.getIfAvailable();
		return new StatusReport(version(), event.getJDA().getGatewayPing(), event.getJDA().getGuildCache().size(),
				Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime()), event.getGuild().getName(),
				p.intelligenceEnabled(), channelSummary(p, false), counter == null ? 0 : counter.countOptedIn(p.guildId()), limitedMode,
				aiStatus == null || !modelAvailable ? null : aiStatus.summary())                                             // DEV-17
				.format() + "\nExtra sources: " + sourcesSummary(p);                                                         // DEV-27
	}

	static final String SHARE_NOTICE = """
			Members with %s who **can't open** %s will get a short DM when something **urgent** that matches their own settings 			is posted there (e.g. *Incident reported in #%s · topic api*). They never see the message text or a link, and nothing 			reaches their inbox or digest. Members who can open the channel are notified as usual.""";

	/** P64: admin-approved alert sharing for members without access to a channel. */
	private String share(SlashCommandInteractionEvent event, long guildId) {
		long actor = event.getUser().getIdLong();
		var channelOpt = event.getOption("channel");
		var roleOpt = event.getOption("role");
		String action = event.getOption("action").getAsString();
		if ("list".equals(action)) {
			var shares = guilds.shares(guildId);
			if (shares.isEmpty()) {
				return "No alerts are shared. Example: `/admin share action:add channel:#prod role:@QA`.";
			}
			StringBuilder sb = new StringBuilder("**Shared urgent alerts** (summary only, for members who can't open the channel)\n");
			shares.forEach(s -> sb.append("• <#").append(s.channelId()).append("> → <@&").append(s.roleId()).append(">\n"));
			return sb.toString();
		}
		if (channelOpt == null || roleOpt == null) {
			throw new UserError("Pick both a `channel` and a `role`.");
		}
		GuildChannel channel = channelOpt.getAsChannel();
		var role = roleOpt.getAsRole();
		if (role.isPublicRole()) {
			throw new UserError("Sharing with @everyone would tell the whole server. If everyone should see it, make the channel public instead.");
		}
		if ("remove".equals(action)) {
			return guilds.removeShare(guildId, actor, channel.getIdLong(), role.getIdLong())
					? "Stopped sharing " + channel.getAsMention() + " with " + role.getAsMention() + "." : "That wasn't shared.";
		}
		if (!SOURCE_TYPES.contains(channel.getType())) {
			throw new UserError(channel.getAsMention() + " is not a text, announcement or forum channel.");
		}
		boolean added = guilds.addShare(guildId, actor, channel.getIdLong(), role.getIdLong());
		return (added ? "Sharing turned on.\n" : "Already shared.\n")
				+ SHARE_NOTICE.formatted(role.getAsMention(), channel.getAsMention(), channel.getName())
				+ (guilds.policy(guildId).reads(channel.getIdLong(), !event.getGuild().getPublicRole().hasAccess(channel)) ? ""
						: "\n⚠️ The bot doesn't read " + channel.getAsMention() + " yet — include it in `/admin setup` (private channels need **Also read private channels** or selecting them).");
	}

	/** V-CFG-01: checked live on every interaction, not only via the command's default permissions. */
	private static void requireManager(IReplyCallback event) {
		if (event.getGuild() == null || !canManage(event.getMember())) {
			throw new UserError(NO_PERMISSION);
		}
	}

	static boolean canManage(Member member) {
		return member != null && member.hasPermission(Permission.MANAGE_SERVER);
	}

	static int parseInt(String raw, String field) {
		try {
			return Integer.parseInt(raw.trim());
		}
		catch (NumberFormatException e) {
			throw new UserError(field + " must be a whole number.");
		}
	}

	private static String version() {
		String v = AdminCommands.class.getPackage().getImplementationVersion();
		return v == null ? "dev" : v;
	}
}
