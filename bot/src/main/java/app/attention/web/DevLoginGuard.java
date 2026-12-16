package app.attention.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fail-fast: local dev sign-in lets anyone who can reach the web port act as <b>any</b> Discord user id (read that
 * member's inbox, change their settings). That is only acceptable without real Discord data — the demo profile and
 * tests, where {@code attention.discord.enabled=false}. With a live bot it would expose real members, so startup stops.
 */
@Component
class DevLoginGuard {

	static final String MESSAGE = "WEB_DEV_LOGIN_ENABLED=true is only allowed when Discord is disabled "
			+ "(attention.discord.enabled=false, e.g. the demo profile): dev sign-in lets anyone act as any Discord user. "
			+ "Use Discord sign-in (DISCORD_CLIENT_SECRET) with a live bot.";

	DevLoginGuard(WebProperties web, @Value("${attention.discord.enabled:true}") boolean discordEnabled) {
		check(web.devLoginEnabled(), discordEnabled);
	}

	static void check(boolean devLoginEnabled, boolean discordEnabled) {
		if (devLoginEnabled && discordEnabled) {
			throw new IllegalStateException(MESSAGE);
		}
	}
}
