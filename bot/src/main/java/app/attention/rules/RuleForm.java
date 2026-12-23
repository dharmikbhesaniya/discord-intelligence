package app.attention.rules;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import app.attention.discordadapter.CustomId;
import app.attention.discordadapter.UserError;
import app.attention.profile.CustomRule;
import app.attention.profile.EventTypes;
import app.attention.profile.Keywords;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;

/**
 * The one form for a custom rule (P62): words, topics, kinds of message, channels and what to do. Used for a new rule,
 * to edit a draft from "Describe in words", and for "Alert me like this". Every part is optional except the action;
 * a rule needs at least one condition.
 */
final class RuleForm {

	static final String PREFIX = "rul";
	static final int MAX_CHANNELS = 10;
	static final Set<ChannelType> CHANNEL_TYPES = EnumSet.of(ChannelType.TEXT, ChannelType.NEWS, ChannelType.FORUM, ChannelType.MEDIA);

	private RuleForm() {
	}

	/** @param topicOptions server topics first, then built-in ones (Discord shows at most 25) */
	static Modal modal(String draftKey, CustomRule draft, List<String> topicOptions) {
		List<String> options = topicOptions.stream().limit(25).toList();
		String phrases = String.join(draft.allPhrases() ? " & " : ", ", draft.phrases());
		TextInput words = TextInput.create("phrases", TextInputStyle.PARAGRAPH)
				.setRequired(false).setRequiredRange(0, 600)
				.setPlaceholder("e.g. deploy failed, build failed   (comma = any of them, & = all of them)")
				.setValue(phrases.isEmpty() ? null : phrases).build();
		StringSelectMenu topics = StringSelectMenu.create("topics")
				.addOptions(options.stream().map(t -> SelectOption.of(t, t)).toList())
				.setDefaultValues(draft.topics().stream().filter(options::contains).toList())
				.setRequired(false).setRequiredRange(0, Math.min(10, options.size()))
				.setPlaceholder("Any topic").build();
		StringSelectMenu types = StringSelectMenu.create("types")
				.addOptions(EventTypes.LABELS.entrySet().stream().map(e -> SelectOption.of(e.getValue(), e.getKey())).toList())
				.setDefaultValues(draft.eventTypes())
				.setRequired(false).setRequiredRange(0, EventTypes.LABELS.size())
				.setPlaceholder("Any kind of message").build();
		EntitySelectMenu channels = EntitySelectMenu.create("channels", EntitySelectMenu.SelectTarget.CHANNEL)
				.setChannelTypes(CHANNEL_TYPES)
				.setDefaultValues(draft.channels().stream().limit(MAX_CHANNELS).map(EntitySelectMenu.DefaultValue::channel).toList())
				.setRequired(false).setRequiredRange(0, MAX_CHANNELS)
				.setPlaceholder("Anywhere").build();
		StringSelectMenu action = StringSelectMenu.create("action")
				.addOption("Notify me right away", CustomRule.Action.NOTIFY.name(), "A DM as soon as it's posted")
				.addOption("Treat as important", CustomRule.Action.IMPORTANT.name(), "DM, digest or inbox depending on urgency")
				.addOption("Only in my digest", CustomRule.Action.DIGEST.name(), "Never a DM by itself; critical alerts still interrupt")
				.addOption("Never notify me", CustomRule.Action.NEVER.name(), "Like muting: beats every other setting")
				.setDefaultValues(draft.action().name())
				.setRequiredRange(1, 1).build();
		return Modal.create(CustomId.of(PREFIX, "form", draftKey), "Alert rule")
				.addComponents(Label.of("Words or phrases", words), Label.of("Topics", topics), Label.of("Kinds of message", types),
						Label.of("Only in these channels", channels), Label.of("When it matches", action))
				.build();
	}

	/** What the member submitted, with the channels as Discord resolved them (visibility is checked by the caller). */
	record Submitted(CustomRule rule, List<GuildChannel> channels) {
	}

	static Submitted parse(ModalInteractionEvent event) {
		String raw = text(event.getValue("phrases"));
		boolean all = raw.contains("&");
		List<String> phrases = Keywords.parse(raw.replace('&', ','));
		if (phrases.size() > CustomRule.MAX_PHRASES) {
			throw new UserError("A rule can have at most " + CustomRule.MAX_PHRASES + " phrases.");
		}
		Set<String> topics = new LinkedHashSet<>(list(event.getValue("topics")));
		Set<String> types = new LinkedHashSet<>(list(event.getValue("types")));
		ModalMapping ch = event.getValue("channels");
		List<GuildChannel> channels = ch == null ? List.of() : new ArrayList<>(ch.getAsMentions().getChannels());
		List<String> actions = list(event.getValue("action"));
		CustomRule.Action action = actions.isEmpty() ? CustomRule.Action.IMPORTANT : CustomRule.Action.valueOf(actions.getFirst());
		Set<Long> ids = new LinkedHashSet<>(channels.stream().map(GuildChannel::getIdLong).toList());
		return new Submitted(new CustomRule(null, RuleProposer.name(phrases, topics, types), phrases, all && phrases.size() > 1, topics,
				types, ids, action), channels);
	}

	private static String text(ModalMapping m) {
		return m == null ? "" : m.getAsString();
	}

	private static List<String> list(ModalMapping m) {
		return m == null ? List.of() : m.getAsStringList();
	}
}
