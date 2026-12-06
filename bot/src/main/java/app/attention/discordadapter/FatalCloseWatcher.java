package app.attention.discordadapter;

import java.util.EnumSet;
import java.util.Set;

import net.dv8tion.jda.api.events.session.ShutdownEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.CloseCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * V-OPS-01: if Discord rejects the connection for a reason that retrying cannot fix
 * (bad token, privileged intents not enabled), log what to do and stop the application
 * instead of running half-connected.
 */
class FatalCloseWatcher extends ListenerAdapter {

	private static final Logger log = LoggerFactory.getLogger(FatalCloseWatcher.class);

	static final Set<CloseCode> FATAL = EnumSet.of(CloseCode.AUTHENTICATION_FAILED, CloseCode.DISALLOWED_INTENTS,
			CloseCode.INVALID_INTENTS, CloseCode.INVALID_SHARD, CloseCode.SHARDING_REQUIRED);

	private final ConfigurableApplicationContext context;

	FatalCloseWatcher(ConfigurableApplicationContext context) {
		this.context = context;
	}

	@Override
	public void onShutdown(ShutdownEvent event) {
		CloseCode code = event.getCloseCode();
		if (code == null || !FATAL.contains(code)) {
			return;
		}
		log.error("Discord closed the connection: {} ({}). {}", code, code.getMeaning(), hint(code));
		Thread.ofVirtual().start(() -> System.exit(SpringApplication.exit(context, () -> 1)));
	}

	static String hint(CloseCode code) {
		return switch (code) {
			case AUTHENTICATION_FAILED -> "Check DISCORD_BOT_TOKEN (reset it in the Developer Portal if it leaked).";
			case DISALLOWED_INTENTS -> "Enable the MESSAGE CONTENT and SERVER MEMBERS privileged intents in the Developer Portal (Bot tab).";
			default -> "This cannot be fixed by reconnecting; check the bot configuration.";
		};
	}
}
