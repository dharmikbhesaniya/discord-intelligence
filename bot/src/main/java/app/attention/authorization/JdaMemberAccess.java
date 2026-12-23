package app.attention.authorization;

import java.util.Set;
import java.util.stream.Collectors;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Access from JDA's live cache, which Discord keeps current through gateway events (role, overwrite and
 * membership changes), so no extra permission cache is needed.
 *
 * <p>JDA's {@code hasAccess} checks VIEW_CHANNEL only. For a <b>private thread</b> Discord also requires
 * membership (or Manage Threads), so that is checked here; unknown membership fails closed.
 */
@Component
class JdaMemberAccess implements MemberAccess {

	private final ObjectProvider<JDA> jda;

	JdaMemberAccess(ObjectProvider<JDA> jda) {
		this.jda = jda;
	}

	@Override
	public Access canView(long guildId, long userId, long channelId, Long threadId) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(guildId);
		Member member = guild == null ? null : guild.getMemberById(userId);
		if (member == null) {
			return Access.UNKNOWN;                                     // V-AUTH-04: not cached → deny
		}
		GuildChannel channel = threadId != null ? guild.getThreadChannelById(threadId) : guild.getGuildChannelById(channelId);
		if (channel == null || !member.hasAccess(channel)) {
			return Access.DENIED;                                      // V-AUTH-02
		}
		if (channel instanceof ThreadChannel thread && !thread.isPublic()) {    // V-AUTH-03
			if (member.hasPermission(thread.getParentChannel(), Permission.MANAGE_THREADS)) {
				return Access.ALLOWED;
			}
			return thread.getThreadMemberById(userId) != null ? Access.ALLOWED : Access.UNKNOWN;
		}
		return Access.ALLOWED;
	}

	@Override
	public java.util.Optional<Boolean> threadPublic(long guildId, long threadId) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(guildId);
		ThreadChannel thread = guild == null ? null : guild.getThreadChannelById(threadId);
		return thread == null ? java.util.Optional.empty() : java.util.Optional.of(thread.isPublic());
	}

	@Override
	public java.util.Optional<Boolean> ageRestricted(long guildId, long channelId) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(guildId);
		GuildChannel c = guild == null ? null : guild.getGuildChannelById(channelId);
		if (c == null) return java.util.Optional.empty();
		return java.util.Optional.of(c instanceof net.dv8tion.jda.api.entities.channel.attribute.IAgeRestrictedChannel a && a.isNSFW());
	}

	@Override
	public java.util.Optional<Boolean> sourcePrivate(long guildId, long channelId, Long threadId) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(guildId);
		if (guild == null) return java.util.Optional.empty();
		GuildChannel parent = guild.getGuildChannelById(channelId);
		if (parent == null) return java.util.Optional.empty();
		if (threadId != null) {
			ThreadChannel thread = guild.getThreadChannelById(threadId);
			if (thread == null || thread.getParentChannel().getIdLong() != channelId) return java.util.Optional.empty();
			if (!thread.isPublic()) return java.util.Optional.of(true);
		}
		return java.util.Optional.of(!guild.getPublicRole().hasAccess(parent));
	}

	@Override
	public Set<Long> roleIds(long guildId, long userId) {
		JDA api = jda.getIfAvailable();
		Guild guild = api == null ? null : api.getGuildById(guildId);
		Member member = guild == null ? null : guild.getMemberById(userId);
		return member == null ? Set.of() : member.getUnsortedRoles().stream().map(r -> r.getIdLong()).collect(Collectors.toSet());
	}

	@Override
	public java.util.Optional<String> channelName(long guildId, long channelId) {
		JDA api = jda.getIfAvailable();
		var channel = api == null ? null : api.getGuildChannelById(channelId);
		return channel == null || channel.getGuild().getIdLong() != guildId ? java.util.Optional.empty()
				: java.util.Optional.of(channel.getName());
	}
}
