package app.attention.enrollment;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.UserError;
import app.attention.profile.EventTypes;
import app.attention.profile.Keywords;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.modals.Modal;

import static app.attention.enrollment.AttentionCommands.PREFIX;

/** Message text, menus, buttons and forms for `/attention` (static, no state). */
final class AttentionViews {

	private AttentionViews() {
	}

	// ------------------------------------------------------------------ views

	/** The text of `/attention events`: built-in kinds via the menu, plus the member's own kinds (P67). */
	static String eventsText(Profile p) {
		StringBuilder sb = new StringBuilder("**Kinds of messages** you care about.");
		if (p.customKinds().isEmpty()) {
			sb.append("\nMissing one? **Add your own kind…** with the words that mean it, e.g. *Customer complaints: refund, chargeback, angry customer*.");
		}
		else {
			sb.append("\n**Your own kinds:**");
			for (var k : p.customKinds()) {
				sb.append("\n• ").append(k.following() ? "✅ " : "⬜ ").append(k.name()).append(" — ").append(String.join(", ", k.phrases()));
			}
		}
		return sb.toString();
	}

	static List<ActionRow> eventsRows(Profile p) {
		List<ActionRow> rows = new ArrayList<>(List.of(ActionRow.of(eventMenu("events", p.eventTypes()))));
		if (!p.customKinds().isEmpty()) {
			List<SelectOption> options = p.customKinds().stream()
					.map(k -> SelectOption.of(cut(k.name(), 100), k.id().toString()).withDescription(cut(String.join(", ", k.phrases()), 100)))
					.toList();
			rows.add(ActionRow.of(StringSelectMenu.create(CustomId.of(PREFIX, "kinds-follow"))
					.setPlaceholder("Your own kinds you follow")
					.addOptions(options)
					.setDefaultValues(p.customKinds().stream().filter(app.attention.profile.CustomKind::following).map(k -> k.id().toString()).toList())
					.setRequiredRange(0, options.size())
					.build()));
			rows.add(ActionRow.of(StringSelectMenu.create(CustomId.of(PREFIX, "kind-remove"))
					.setPlaceholder("Remove one of your kinds…")
					.addOptions(options)
					.setRequiredRange(1, 1)
					.build()));
		}
		int room = app.attention.profile.CustomKind.MAX_PER_MEMBER - p.customKinds().size();
		// DEV-11: ready-made kinds the member hasn't added yet (Discord allows 5 rows: this is the 4th at most).
		java.util.Set<String> have = p.customKinds().stream().map(k -> k.name().toLowerCase(java.util.Locale.ROOT)).collect(Collectors.toSet());
		List<SelectOption> presets = app.attention.profile.KindPresets.ALL.stream()
				.filter(k -> !have.contains(k.name().toLowerCase(java.util.Locale.ROOT)))
				.map(k -> SelectOption.of(k.name(), k.key()).withDescription(cut(String.join(", ", k.words()), 100)))
				.toList();
		if (room > 0 && !presets.isEmpty()) {
			rows.add(ActionRow.of(StringSelectMenu.create(CustomId.of(PREFIX, "kind-preset"))
					.setPlaceholder("Add a ready-made kind… (jobs, internships, hackathons…)")
					.addOptions(presets)
					.setRequiredRange(1, Math.min(room, presets.size()))
					.build()));
		}
		if (room > 0) {
			rows.add(ActionRow.of(Button.secondary(CustomId.of(PREFIX, "kind-add"), "Add your own kind…")));
		}
		return rows;
	}

	static Modal customKindModal() {
		return Modal.create(CustomId.of(PREFIX, "kind-modal"), "Your own kind of message")
				.addComponents(
						Label.of("Name", TextInput.create("name", TextInputStyle.SHORT)
								.setRequiredRange(1, app.attention.profile.CustomKind.MAX_NAME)
								.setPlaceholder("e.g. Customer complaints").build()),
						Label.of("Words that mean it (comma or one per line)", TextInput.create("words", TextInputStyle.PARAGRAPH)
								.setRequiredRange(2, 800)
								.setPlaceholder("e.g. refund, chargeback, angry customer").build()))
				.build();
	}

	static String cut(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max - 1) + "…";
	}


	/**
	 * DEV-31: a "start from a template" menu first; then the topic, kind and delivery menus showing the draft's choices (a
	 * template's, or the member's own), all still editable; nothing is saved until "Save and opt in".
	 */
	static List<ActionRow> setupRows(List<String> topicOptions, SetupDrafts.Draft draft) {
		StringSelectMenu templates = StringSelectMenu.create(CustomId.of(PREFIX, "setup-template"))
				.setPlaceholder("Start from a template (optional, you can change everything)")
				.addOptions(SetupTemplates.ALL.stream().map(t -> SelectOption.of(t.name(), t.id()).withDescription(t.description())).toList())
				.setRequiredRange(1, 1).build();
		return List.of(
				ActionRow.of(templates),
				ActionRow.of(topicMenu("setup-topics", "Topics you care about (pick 1–10)", topicOptions, draft == null ? Set.of() : draft.topics(), 1)),
				ActionRow.of(eventMenu("setup-events", draft == null ? Set.of() : draft.eventTypes())),
				ActionRow.of(modeMenu("setup-mode", draft == null ? Enrollment.DeliveryMode.IMMEDIATE : draft.mode())),
				ActionRow.of(Button.success(CustomId.of(PREFIX, "setup-save"), "Save and opt in"),
						Button.secondary(CustomId.of(PREFIX, "setup-cancel"), "Cancel")));
	}

	static StringSelectMenu topicMenu(String action, String placeholder, List<String> ids, Set<String> selected, int min) {
		int max = action.startsWith("setup") ? 10 : ProfileService.MAX_TOPICS;
		List<String> options = ids.stream().limit(25).toList();
		return StringSelectMenu.create(CustomId.of(PREFIX, action))
				.setPlaceholder(placeholder)
				.addOptions(options.stream().map(t -> SelectOption.of(t, t)).toList())
				.setDefaultValues(selected.stream().filter(options::contains).toList())
				.setRequiredRange(min, Math.min(max, options.size()))
				.build();
	}

	static StringSelectMenu eventMenu(String action, Set<String> selected) {
		return StringSelectMenu.create(CustomId.of(PREFIX, action))
				.setPlaceholder("Kinds of messages you care about")
				.addOptions(EventTypes.LABELS.entrySet().stream().map(e -> SelectOption.of(e.getValue(), e.getKey())).toList())
				.setDefaultValues(selected)
				.setRequiredRange(0, EventTypes.LABELS.size())
				.build();
	}

	static StringSelectMenu modeMenu(String action, Enrollment.DeliveryMode current) {
		return StringSelectMenu.create(CustomId.of(PREFIX, action))
				.setPlaceholder("How to notify you")
				.addOptions(java.util.Arrays.stream(Enrollment.DeliveryMode.values())
						.map(m -> SelectOption.of(shortLabel(m), m.name()).withDescription(m.label.substring(m.label.indexOf('—') + 2)))
						.toList())
				.setDefaultValues(current.name())
				.setRequiredRange(1, 1)
				.build();
	}

	static EntitySelectMenu channelMenu(String action, String placeholder, Profile p, Profile.ChannelLevel level) {
		return EntitySelectMenu.create(CustomId.of(PREFIX, action), EntitySelectMenu.SelectTarget.CHANNEL)
				.setChannelTypes(ChannelType.TEXT, ChannelType.NEWS, ChannelType.FORUM, ChannelType.MEDIA)
				.setPlaceholder(placeholder)
				.setRequiredRange(0, ProfileService.MAX_CHANNELS_PER_LEVEL)
				.setDefaultValues(p.channels().entrySet().stream().filter(e -> e.getValue() == level).limit(25)
						.map(e -> EntitySelectMenu.DefaultValue.channel(e.getKey())).toList())
				.build();
	}

	static Modal scheduleModal(Enrollment e) {
		String quiet = e.quietStart() == null ? null : e.quietStart() + "-" + e.quietEnd();
		return Modal.create(CustomId.of(PREFIX, "notify-times"), "Notification schedule")
				.addComponents(
						Label.of("Daily digest time (24h, e.g. 17:00)", TextInput.create("digest", TextInputStyle.SHORT)
								.setValue(e.digestTime().toString()).setRequiredRange(4, 5).build()),
						Label.of("Quiet hours (e.g. 23:00-08:00, empty = none)", TextInput.create("quiet", TextInputStyle.SHORT)
								.setValue(quiet).setRequired(false).setMaxLength(11).build()),
						Label.of("Time zone (e.g. Europe/Berlin, Asia/Kolkata)", TextInput.create("timezone", TextInputStyle.SHORT)
								.setValue(e.timezone()).setRequiredRange(1, 64).build()),
						Label.of("Max notifications per hour (1–30)", TextInput.create("cap", TextInputStyle.SHORT)
								.setValue(String.valueOf(e.hourlyCap())).setRequiredRange(1, 2).build()))
				.build();
	}

	static String describe(Enrollment e, Profile p) {
		return """
				**Your settings in this server** (%s)
				Topics: %s
				Muted topics: %s
				Keywords: %s
				Always notify for: %s
				Important channels: %s
				Ignored channels: %s
				Kinds of messages: %s
				Your rules: %s
				Delivery: %s
				Digest at %s %s, quiet hours %s, max %d per hour"""
				.formatted(e.status() == Enrollment.Status.PAUSED ? "paused" : "active",
						list(p.topics()), list(p.mutedTopics()), list(p.keywords()), list(p.alwaysKeywords()),
						list(channels(p, Profile.ChannelLevel.HIGH)), list(channels(p, Profile.ChannelLevel.IGNORE)),
						list(java.util.stream.Stream.concat(p.eventTypes().stream().map(EventTypes.LABELS::get),
								p.customKinds().stream().filter(app.attention.profile.CustomKind::following).map(k -> k.name() + " (your own)")).toList()),
						p.rules().isEmpty() ? "none (add with `/attention rules`)" : p.rules().size() + " — see `/attention rules`",
						shortLabel(e.deliveryMode()),
						e.digestTime(), e.timezone(), e.quietStart() == null ? "off" : e.quietStart() + "–" + e.quietEnd(), e.hourlyCap());
	}

	static String notificationsText(Enrollment e) {
		return "**Notifications.** Currently: **%s**. Digest at %s (%s), quiet hours %s, at most %d per hour.\n%s"
				.formatted(shortLabel(e.deliveryMode()), e.digestTime(), e.timezone(),
						e.quietStart() == null ? "off" : e.quietStart() + "–" + e.quietEnd(), e.hourlyCap(),
						(e.skipNativePings() ? "When you're @mentioned, Discord pings you and the bot doesn't DM you again."
								: "When you're @mentioned, Discord pings you and the bot DMs you too.")
								+ (e.ageRestrictedOptIn() ? "\nAge-restricted channels: **on** (if this server's admins allow them)."
										: "\nAge-restricted channels: **off** (you aren't alerted about them)."));
	}

	static List<ActionRow> notificationRows(Enrollment e) {
		return List.of(ActionRow.of(modeMenu("notify-mode", e.deliveryMode())),
				ActionRow.of(Button.secondary(CustomId.of(PREFIX, "notify-times"), "Digest time, quiet hours, limits…"),
						Button.secondary(CustomId.of(PREFIX, "notify-pings"),
								e.skipNativePings() ? "Also DM me when I'm @mentioned" : "Don't DM me when Discord pings me"),
						Button.secondary(CustomId.of(PREFIX, "notify-age"),
								e.ageRestrictedOptIn() ? "Turn age-restricted channels off" : "Include age-restricted channels")));
	}

	// ------------------------------------------------------------------ helpers

	static List<ChannelChoice> existing(Profile p, Profile.ChannelLevel level) {
		return p.channels().entrySet().stream().filter(e -> e.getValue() == level)
				.map(e -> new ChannelChoice(e.getKey(), "<#" + e.getKey() + ">", true)).toList();
	}

	static List<String> channels(Profile p, Profile.ChannelLevel level) {
		return p.channels().entrySet().stream().filter(e -> e.getValue() == level).map(e -> "<#" + e.getKey() + ">").toList();
	}

	static Enrollment.DeliveryMode mode(Set<String> values) {
		try {
			return Enrollment.DeliveryMode.valueOf(values.iterator().next());
		}
		catch (RuntimeException e) {
			throw new UserError("Pick one delivery mode.");
		}
	}

	static String shortLabel(Enrollment.DeliveryMode m) {
		return m.label.substring(0, m.label.indexOf('—')).strip();
	}

	static String saved(String what, java.util.Collection<String> items) {
		return "Saved — " + what + ": " + list(items);
	}

	static String list(java.util.Collection<String> items) {
		return items.isEmpty() ? "none" : String.join(", ", items);
	}

	static String value(ModalInteractionEvent event, String id) {
		var v = event.getValue(id);
		return v == null ? "" : v.getAsString();
	}

	static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

	static void reply(IReplyCallback event, String text) {
		event.reply(text).setEphemeral(true).queue();
	}
}
