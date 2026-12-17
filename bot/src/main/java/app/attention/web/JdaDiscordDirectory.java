package app.attention.web;

import java.lang.management.ManagementFactory;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Live JDA-backed implementation of {@link DiscordDirectory}. Fails closed when Discord or member state is unavailable. */
@Component
class JdaDiscordDirectory implements DiscordDirectory {

	private static final Set<ChannelType> SOURCE_TYPES = EnumSet.of(
			ChannelType.TEXT, ChannelType.NEWS, ChannelType.FORUM, ChannelType.MEDIA);

	private final ObjectProvider<JDA> jdaProvider;
	private final WebProperties webProperties;
	private final boolean limitedMode;
	private final boolean modelAvailable;

	JdaDiscordDirectory(ObjectProvider<JDA> jdaProvider, WebProperties webProperties,
			@Value("${attention.discord.message-content-intent:true}") boolean contentIntent,
			@Value("${attention.model.decision:auto}") String decision, @Value("${attention.model.writer:auto}") String writer,
			@Value("${attention.model.jev.api-key:}") String jevKey, @Value("${attention.model.claude.api-key:}") String claudeKey,
			@Value("${attention.model.openai.api-key:}") String openAiKey) {
		this.jdaProvider = jdaProvider;
		this.webProperties = webProperties;
		this.limitedMode = !contentIntent;
		// Some AI is configured (P68, P69): Jev for decisions, or the chosen writer with its key.
		this.modelAvailable = app.attention.guild.AiSetup.configured(decision, writer, jevKey, claudeKey, openAiKey);
	}

	@Override
	public BotRuntimeInfo runtimeInfo() {
		JDA jda = jdaProvider.getIfAvailable();
		String clientId = webProperties.discordClientId();
		boolean connected = jda != null && jda.getStatus() == JDA.Status.CONNECTED;
		if ((clientId == null || clientId.isBlank()) && jda != null) {
			try {
				clientId = jda.getSelfUser().getApplicationId();
			}
			catch (RuntimeException ignored) {
				clientId = "";
			}
		}
		long ping = jda == null ? -1 : jda.getGatewayPing();
		long guilds = jda == null ? 0 : jda.getGuildCache().size();
		long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;
		return new BotRuntimeInfo(clientId == null ? "" : clientId, connected, ping, guilds, uptimeSeconds, limitedMode, modelAvailable);
	}

	@Override
	public Optional<GuildSnapshot> guild(long guildId) {
		JDA jda = jdaProvider.getIfAvailable();
		Guild guild = jda == null ? null : jda.getGuildById(guildId);
		if (guild == null) {
			return Optional.empty();
		}
		Member self = guild.getSelfMember();
		Role publicRole = guild.getPublicRole();
		List<ChannelInfo> channels = guild.getChannels().stream()
				.filter(ch -> SOURCE_TYPES.contains(ch.getType()))
				.sorted(Comparator.comparing(GuildChannel::getName, String.CASE_INSENSITIVE_ORDER))
				.map(ch -> new ChannelInfo(
						ch.getIdLong(),
						ch.getName(),
						ch.getType().name(),
						!publicRole.hasAccess(ch),
						self.hasAccess(ch)))
				.toList();
		List<RoleInfo> roles = guild.getRoles().stream()
				.sorted(Comparator.comparingInt(Role::getPosition).reversed())
				.map(r -> new RoleInfo(r.getIdLong(), r.getName(), r.isPublicRole(), r.getColors().getPrimaryRaw()))
				.toList();
		return Optional.of(new GuildSnapshot(guild.getIdLong(), guild.getName(), guild.getIconUrl(), channels, roles));
	}

	@Override
	public Optional<MemberSnapshot> member(long guildId, long userId) {
		JDA jda = jdaProvider.getIfAvailable();
		Guild guild = jda == null ? null : jda.getGuildById(guildId);
		if (guild == null) {
			return Optional.empty();
		}
		Member m = guild.getMemberById(userId);
		if (m == null) {
			try {
				m = guild.retrieveMemberById(userId).complete();
			}
			catch (RuntimeException ignored) {
				return Optional.empty();
			}
		}
		if (m == null) {
			return Optional.empty();
		}
		final Member resolved = m;
		Set<Long> visible = guild.getChannels().stream()
				.filter(ch -> SOURCE_TYPES.contains(ch.getType()))
				.filter(resolved::hasAccess)
				.map(GuildChannel::getIdLong)
				.collect(Collectors.toCollection(LinkedHashSet::new));
		Set<Long> roleIds = resolved.getRoles().stream().map(Role::getIdLong).collect(Collectors.toSet());
		return Optional.of(new MemberSnapshot(
				userId,
				resolved.getEffectiveName(),
				resolved.getEffectiveAvatarUrl(),
				resolved.getUser().isBot(),
				resolved.hasPermission(Permission.MANAGE_SERVER),
				visible,
				roleIds));
	}
}
