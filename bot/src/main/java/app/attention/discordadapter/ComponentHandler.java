package app.attention.discordadapter;

import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;

/**
 * Buttons, select menus and modals owned by a module. Custom ids look like
 * {@code <prefix>:<action>[:<arg>...]} and must stay under Discord's 100-character limit.
 * The router dispatches by prefix; unimplemented kinds fail loudly in tests.
 */
public interface ComponentHandler {

	String prefix();

	default void onButton(ButtonInteractionEvent event, CustomId id) {
		throw new UnsupportedOperationException("button " + id);
	}

	default void onStringSelect(StringSelectInteractionEvent event, CustomId id) {
		throw new UnsupportedOperationException("string select " + id);
	}

	default void onEntitySelect(EntitySelectInteractionEvent event, CustomId id) {
		throw new UnsupportedOperationException("entity select " + id);
	}

	default void onModal(ModalInteractionEvent event, CustomId id) {
		throw new UnsupportedOperationException("modal " + id);
	}
}
