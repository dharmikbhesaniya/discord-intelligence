package app.attention.enrollment;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import app.attention.discordadapter.ComponentHandler;
import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.SlashCommandHandler;
import app.attention.discordadapter.UserError;
import app.attention.profile.TopicCatalog;
import app.attention.profile.EventTypes;
import app.attention.profile.Keywords;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.springframework.stereotype.Component;

import static app.attention.enrollment.AttentionViews.*;

/**
 * /attention — each member's opt-in and personal settings (F3, F8 settings side, F11, F12).
 * Everything is ephemeral: no member's settings are ever visible to others (V-INT-04).
 */
@Component
class AttentionCommands implements SlashCommandHandler, ComponentHandler {

	static final String PREFIX = "attn";
	static final String CONSENT = """
			**Attention Bot — personal notifications**
			I'll tell you about messages that match what *you* choose here, in channels this server's admins allow and you can see.

			• I only use the settings you pick. I don't guess your interests or track who you talk to.
			• Message text is kept briefly (encrypted) to decide what matters, then deleted.
			• Change anything with `/attention`, pause with `/attention pause`, delete everything with `/attention forget`.

			Pick your topics, the kinds of messages you care about and how to be notified, then press **Save and opt in**.""";

	private final EnrollmentService enrollments;
	private final ProfileService profiles;
	private final TopicCatalog topics;
	private final SetupDrafts drafts;

	private boolean limitedMode;

	@org.springframework.beans.factory.annotation.Value("${attention.discord.message-content-intent:true}")
	void setContentIntent(boolean contentIntent) {
		this.limitedMode = !contentIntent;
	}

	AttentionCommands(EnrollmentService enrollments, ProfileService profiles, TopicCatalog topics, SetupDrafts drafts) {
		this.enrollments = enrollments;
		this.profiles = profiles;
		this.topics = topics;
		this.drafts = drafts;
	}

	@Override
	public SlashCommandData definition() {
		return Commands.slash("attention", "Your personal notification settings")
				.addSubcommands(
						new SubcommandData("setup", "Opt in and choose what matters to you"),
						new SubcommandData("profile", "Show your current settings"),
						new SubcommandData("topics", "Topics to watch or mute"),
						new SubcommandData("keywords", "Keywords to watch, and keywords that always notify you"),
						new SubcommandData("channels", "Channels that matter most, and channels to ignore"),
						new SubcommandData("events", "Kinds of messages you care about"),
						new SubcommandData("notifications", "How and when to notify you"),
						new SubcommandData("pause", "Stop notifications for now"),
						new SubcommandData("resume", "Start notifications again"),
						new SubcommandData("forget", "Delete all your data in this server"))
				.setContexts(InteractionContextType.GUILD);
	}

	@Override
	public String prefix() {
		return PREFIX;
	}

	// ------------------------------------------------------------------ slash command

	@Override
	public void handle(SlashCommandInteractionEvent event) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		switch (String.valueOf(event.getSubcommandName())) {
			case "setup" -> {
				drafts.take(new SetupDrafts.Key(g, u));
				String text = limitedMode ? CONSENT + "\n\n⚠️ This bot runs in **limited mode**: it only reads messages that mention it, or that "
						+ "members share with right-click → *Apps → Track this*." : CONSENT;
				event.reply(new MessageCreateBuilder().setContent(text).setComponents(setupRows(g)).build()).setEphemeral(true).queue();
			}
			case "profile" -> {
				Enrollment e = enrollments.requireEnrolled(g, u);
				reply(event, describe(e, profiles.profile(g, u)));
			}
			case "topics" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				List<String> server = new ArrayList<>(topics.serverTopics(g).keySet());
				List<ActionRow> rows = new ArrayList<>(List.of(
						ActionRow.of(topicMenu("topics-watch", "Topics to watch", topics.defaultIds(), p.topics(), 0)),
						ActionRow.of(topicMenu("topics-mute", "Topics to mute", topics.defaultIds(), p.mutedTopics(), 0))));
				if (!server.isEmpty()) {
					// Server-defined topics (P63) get their own menus: Discord allows at most 25 options per menu.
					rows.add(ActionRow.of(topicMenu("topics-swatch", "This server's topics to watch", server, p.topics(), 0)));
					rows.add(ActionRow.of(topicMenu("topics-smute", "This server's topics to mute", server, p.mutedTopics(), 0)));
				}
				event.reply(new MessageCreateBuilder().setContent("**Topics.** Watched topics raise a message's importance for you; muted topics never notify you."
						+ (server.isEmpty() ? "" : "\nThe last two menus are topics your server's admins added."))
						.setComponents(rows).build()).setEphemeral(true).queue();
			}
			case "keywords" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				event.replyModal(Modal.create(CustomId.of(PREFIX, "keywords"), "Keywords")
						.addComponents(
								Label.of("Watch (comma or one per line)", TextInput.create("watch", TextInputStyle.PARAGRAPH)
										.setValue(blankToNull(String.join(", ", p.keywords()))).setRequired(false).setMaxLength(2000).build()),
								Label.of("Always notify me for", TextInput.create("always", TextInputStyle.PARAGRAPH)
										.setValue(blankToNull(String.join(", ", p.alwaysKeywords()))).setRequired(false).setMaxLength(2000).build()))
						.build()).queue();
			}
			case "channels" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				event.reply(new MessageCreateBuilder().setContent("**Channels.** Important channels count more for you; ignored channels never notify you. You can only pick channels you can see.")
						.setComponents(ActionRow.of(channelMenu("channels-high", "Important channels", p, Profile.ChannelLevel.HIGH)),
								ActionRow.of(channelMenu("channels-ignore", "Channels to ignore", p, Profile.ChannelLevel.IGNORE)))
						.build()).setEphemeral(true).queue();
			}
			case "events" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				event.reply(new MessageCreateBuilder().setContent(eventsText(p)).setComponents(eventsRows(p)).build())
						.setEphemeral(true).queue();
			}
			case "notifications" -> {
				Enrollment e = enrollments.requireEnrolled(g, u);
				event.reply(new MessageCreateBuilder().setContent(notificationsText(e)).setComponents(notificationRows(e))
						.build()).setEphemeral(true).queue();
			}
			case "pause" -> {
				enrollments.pause(g, u);
				reply(event, "Paused. I won't process anything for you until `/attention resume`.");
			}
			case "resume" -> {
				enrollments.resume(g, u);
				reply(event, "Welcome back — notifications are on again.");
			}
			case "forget" -> event.reply(new MessageCreateBuilder()
					.setContent("This deletes **all** your settings and data for this server. This can't be undone.")
					.setComponents(ActionRow.of(Button.danger(CustomId.of(PREFIX, "forget-confirm"), "Delete everything"),
							Button.secondary(CustomId.of(PREFIX, "forget-cancel"), "Cancel")))
					.build()).setEphemeral(true).queue();
			default -> throw new UserError("Unknown subcommand.");
		}
	}

	// ------------------------------------------------------------------ components

	@Override
	public void onStringSelect(StringSelectInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		Set<String> values = new LinkedHashSet<>(event.getValues());
		SetupDrafts.Key key = new SetupDrafts.Key(g, u);
		switch (id.action()) {
			case "kinds-follow" -> {
				enrollments.requireEnrolled(g, u);
				profiles.setFollowedCustomKinds(g, u, values.stream().map(java.util.UUID::fromString).collect(Collectors.toSet()));
				reply(event, saved("Your own kinds you follow", profiles.profile(g, u).customKinds().stream()
						.filter(k -> values.contains(k.id().toString())).map(app.attention.profile.CustomKind::name).toList()));
			}
			case "kind-preset" -> {
				enrollments.requireEnrolled(g, u);
				List<String> added = new ArrayList<>();
				for (String preset : values) {
					added.add(profiles.addPresetKind(g, u, preset).name());
				}
				reply(event, "Added and following: **" + String.join("**, **", added) + "**. Messages with their words now count like a kind you follow; "
						+ "urgency decides DM, digest or inbox. Run `/attention events` to untick or remove them.");
			}
			case "kind-remove" -> {
				enrollments.requireEnrolled(g, u);
				boolean removed = profiles.removeCustomKind(g, u, java.util.UUID.fromString(values.iterator().next()));
				reply(event, removed ? "Removed. Run `/attention events` to see the rest." : "That kind was already gone.");
			}
			case "setup-template" -> {
				// DEV-31: pre-fill only; the member reviews every menu and confirms with "Save and opt in".
				SetupTemplates.Template t = SetupTemplates.find(values.iterator().next())
						.orElseThrow(() -> new UserError("That template no longer exists. Run `/attention setup` again."));
				List<String> options = setupTopicOptions(g);
				Set<String> chosen = new LinkedHashSet<>(t.topics());
				chosen.retainAll(options);
				SetupDrafts.Draft d = drafts.update(key, chosen, new LinkedHashSet<>(t.eventTypes()), t.mode());
				event.editMessage(new net.dv8tion.jda.api.utils.messages.MessageEditBuilder()
						.setContent(CONSENT + "\n\n**Template: " + t.name() + "** — " + t.description()
								+ ". Check the menus below, change anything, then **Save and opt in**. Nothing is saved yet.")
						.setComponents(AttentionViews.setupRows(options, d)).build()).queue();
			}
			case "setup-topics" -> { drafts.update(key, values, null, null); event.deferEdit().queue(); }
			case "setup-events" -> { drafts.update(key, null, values, null); event.deferEdit().queue(); }
			case "setup-mode" -> { drafts.update(key, null, null, mode(values)); event.deferEdit().queue(); }
			case "topics-watch", "topics-swatch" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				Set<String> watch = merge(p.topics(), values, "topics-swatch".equals(id.action()), g);
				String warning = profiles.setTopics(g, u, watch, p.mutedTopics());
				reply(event, saved("Watched topics", watch) + (warning == null ? "" : "\n" + warning));
			}
			case "topics-mute", "topics-smute" -> {
				enrollments.requireEnrolled(g, u);
				Profile p = profiles.profile(g, u);
				Set<String> mute = merge(p.mutedTopics(), values, "topics-smute".equals(id.action()), g);
				String warning = profiles.setTopics(g, u, p.topics(), mute);
				reply(event, saved("Muted topics", mute) + (warning == null ? "" : "\n" + warning));
			}
			case "events" -> {
				enrollments.requireEnrolled(g, u);
				profiles.setEventTypes(g, u, values);
				reply(event, saved("Kinds of messages", values.stream().map(EventTypes.LABELS::get).toList()));
			}
			case "notify-mode" -> {
				enrollments.setDeliveryMode(g, u, mode(values));
				reply(event, "Saved: " + mode(values).label);
			}
			default -> throw new UserError("This menu is no longer valid. Run the command again.");
		}
	}

	@Override
	public void onEntitySelect(EntitySelectInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		enrollments.requireEnrolled(g, u);
		Member member = event.getMember();
		List<ChannelChoice> picked = event.getMentions().getChannels().stream()
				.map(ch -> new ChannelChoice(ch.getIdLong(), ch.getAsMention(), member != null && member.hasAccess(ch)))
				.toList();
		Profile p = profiles.profile(g, u);
		switch (id.action()) {
			case "channels-high" -> profiles.setChannels(g, u, picked, existing(p, Profile.ChannelLevel.IGNORE));
			case "channels-ignore" -> profiles.setChannels(g, u, existing(p, Profile.ChannelLevel.HIGH), picked);
			default -> throw new UserError("This menu is no longer valid. Run the command again.");
		}
		reply(event, saved(id.action().equals("channels-high") ? "Important channels" : "Ignored channels",
				picked.stream().map(ChannelChoice::mention).toList()));
	}

	@Override
	public void onButton(ButtonInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		switch (id.action()) {
			case "kind-add" -> {
				enrollments.requireEnrolled(g, u);
				event.replyModal(customKindModal()).queue();
			}
			case "setup-save" -> {
				SetupDrafts.Draft d = drafts.take(new SetupDrafts.Key(g, u));
				if (d == null || d.topics().isEmpty()) {
					throw new UserError("Pick at least one topic first (menus expire after 10 minutes — run `/attention setup` again if needed).");
				}
				Enrollment e = enrollments.optIn(g, u, event.getUser().isBot(), d.topics(), d.eventTypes(), d.mode());
				event.editMessage("You're set! " + describe(e, profiles.profile(g, u))
						+ "\n\nFine-tune with `/attention keywords`, `/attention channels` and `/attention notifications`.")
						.setComponents().queue();
			}
			case "setup-cancel" -> {
				drafts.take(new SetupDrafts.Key(g, u));
				event.editMessage("Cancelled — nothing was saved.").setComponents().queue();
			}
			case "notify-times" -> {
				Enrollment e = enrollments.requireEnrolled(g, u);
				event.replyModal(scheduleModal(e)).queue();
			}
			case "notify-age" -> {
				Enrollment e = enrollments.requireEnrolled(g, u);
				enrollments.setAgeRestrictedOptIn(g, u, !e.ageRestrictedOptIn());
				Enrollment now = enrollments.requireEnrolled(g, u);
				event.editMessage(new net.dv8tion.jda.api.utils.messages.MessageEditBuilder().setContent(notificationsText(now))
						.setComponents(notificationRows(now)).build()).queue();
			}
			case "notify-pings" -> {
				Enrollment e = enrollments.requireEnrolled(g, u);
				enrollments.setSkipNativePings(g, u, !e.skipNativePings());
				Enrollment now = enrollments.requireEnrolled(g, u);
				event.editMessage(new net.dv8tion.jda.api.utils.messages.MessageEditBuilder().setContent(notificationsText(now))
						.setComponents(notificationRows(now)).build()).queue();
			}
			case "forget-confirm" -> {
				int n = enrollments.forget(g, u);
				event.editMessage(n == 0 ? "There was nothing stored about you here." : "Done — everything about you in this server is deleted.")
						.setComponents().queue();
			}
			case "forget-cancel" -> event.editMessage("Cancelled — nothing was deleted.").setComponents().queue();
			default -> throw new UserError("This button is no longer valid. Run the command again.");
		}
	}

	@Override
	public void onModal(ModalInteractionEvent event, CustomId id) {
		long g = event.getGuild().getIdLong();
		long u = event.getUser().getIdLong();
		switch (id.action()) {
			case "kind-modal" -> {
				enrollments.requireEnrolled(g, u);
				var k = profiles.addCustomKind(g, u, value(event, "name"), value(event, "words"));
				reply(event, "Saved your own kind **" + k.name() + "** (" + String.join(", ", k.phrases()) + ").\n"
						+ "Messages with these words now count like a kind you follow: relevant to you, and urgency decides DM, digest or inbox.");
			}
			case "keywords" -> {
				enrollments.requireEnrolled(g, u);
				List<String> watch = Keywords.parse(value(event, "watch"));
				List<String> always = Keywords.parse(value(event, "always"));
				profiles.setKeywords(g, u, watch, always);
				reply(event, saved("Watched keywords", watch) + "\n" + saved("Always notify", always));
			}
			case "notify-times" -> {
				Schedule s = Schedule.parse(value(event, "digest"), value(event, "quiet"), value(event, "timezone"), value(event, "cap"));
				enrollments.setSchedule(g, u, s);
				reply(event, "Saved: digest at %s, quiet hours %s (%s), at most %d notifications per hour."
						.formatted(s.digestTime(), s.quietStart() == null ? "off" : s.quietStart() + "–" + s.quietEnd(), s.timezone(), s.hourlyCap()));
			}
			default -> throw new UserError("This form is no longer valid. Run the command again.");
		}
	}

	/**
	 * One menu shows either the built-in or the server's topics; saving it keeps the member's choices from the other
	 * menu (P63).
	 */
	private Set<String> merge(Set<String> current, Set<String> chosen, boolean serverMenu, long g) {
		Set<String> server = topics.serverTopics(g).keySet();
		Set<String> out = new java.util.LinkedHashSet<>();
		current.stream().filter(t -> serverMenu != server.contains(t)).forEach(out::add);
		out.addAll(chosen);
		return out;
	}

	private List<ActionRow> setupRows(long g) {
		return AttentionViews.setupRows(setupTopicOptions(g), null);
	}

	private List<String> setupTopicOptions(long g) {
		List<String> options = new ArrayList<>(topics.serverTopics(g).keySet());
		options.addAll(topics.defaultIds());
		return options;
	}
}
