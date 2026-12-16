package app.attention.web;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Live Discord metadata and per-member permission snapshots used by the web dashboard.
 * Backed by JDA in production and replaceable in tests when Discord is disabled.
 */
public interface DiscordDirectory {

	record BotRuntimeInfo(String clientId, boolean discordConnected, long gatewayPingMs, long guildCount,
			long uptimeSeconds, boolean limitedMode, boolean modelAvailable) {
	}

	record ChannelInfo(long id, String name, String type, boolean isPrivate, boolean botHasAccess) {
	}

	record RoleInfo(long id, String name, boolean isPublicRole, int colorRgb) {
	}

	record GuildSnapshot(long guildId, String name, String iconUrl, List<ChannelInfo> channels, List<RoleInfo> roles) {
	}

	record MemberSnapshot(long userId, String displayName, String avatarUrl, boolean isBot,
			boolean canManageServer, Set<Long> visibleChannelIds, Set<Long> roleIds) {
	}

	BotRuntimeInfo runtimeInfo();

	Optional<GuildSnapshot> guild(long guildId);

	Optional<MemberSnapshot> member(long guildId, long userId);
}
