package app.attention.discordadapter;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.hooks.EventListener;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.ChunkingFilter;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the single JDA connection. Intents and caches follow bot blueprint §4.1:
 * guilds/channels/roles are always cached (implicit GUILDS intent); only opted-in members are cached
 * ({@link MemberCacheFilter}); member permission overrides are cached
 * so per-user channel access can be computed correctly. Every Spring bean that is a JDA
 * {@link EventListener} (e.g. a module's {@code ListenerAdapter}) is registered automatically.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "attention.discord.enabled", matchIfMissing = true)
class JdaConfiguration {

	/** SCHEDULED_EVENTS (DEV-27) isn't privileged; events are only used where a server's admin turned them on. */
	static final Set<GatewayIntent> INTENTS = EnumSet.of(GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT,
			GatewayIntent.GUILD_MEMBERS, GatewayIntent.SCHEDULED_EVENTS);

	@Bean(destroyMethod = "shutdown")
	JDA jda(DiscordProperties properties, List<EventListener> listeners, ObjectProvider<MemberCacheFilter> cacheFilter,
			ConfigurableApplicationContext context) {
		MemberCacheFilter filter = cacheFilter.getIfAvailable(() -> (g, u) -> false);
		EnumSet<GatewayIntent> intents = EnumSet.copyOf(INTENTS);
		if (!properties.messageContentIntent()) {
			intents.remove(GatewayIntent.MESSAGE_CONTENT);                    // F16 limited mode
		}
		return JDABuilder.createLight(properties.token(), intents)
				.enableCache(CacheFlag.MEMBER_OVERRIDES, CacheFlag.SCHEDULED_EVENTS)   // update events need the cached event
				.setMemberCachePolicy(member -> filter.shouldCache(member.getGuild().getIdLong(), member.getIdLong()))
				.setChunkingFilter(ChunkingFilter.NONE)
				.addEventListeners(listeners.toArray())
				.addEventListeners(new FatalCloseWatcher(context))
				.build();
	}

	@Bean
	DiscordHealthIndicator discord(JDA jda) {
		return new DiscordHealthIndicator(jda);
	}
}
