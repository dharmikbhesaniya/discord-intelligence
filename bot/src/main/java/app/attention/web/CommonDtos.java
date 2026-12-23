package app.attention.web;

import java.util.List;

/**
 * Shared web API payloads: the server list and the option, channel, role and topic records used across pages.
 * Discord snowflakes are serialized as strings for JavaScript safety.
 */
final class CommonDtos {

	private CommonDtos() {
	}

	record ServerListResponse(
			List<ActiveServerSummary> servers,
			List<InvitableServerSummary> invitableServers,
			String botInviteUrl) {
	}

	record ActiveServerSummary(
			String guildId,
			String name,
			String iconUrl,
			boolean intelligenceEnabled,
			boolean canManageServer,
			long optedInMembers,
			String enrollmentStatus) {
	}

	record InvitableServerSummary(
			String guildId,
			String name,
			String iconUrl,
			String inviteUrl) {
	}

	record OptionDto(String id, String label, String description) {
	}

	record ChannelDto(String id, String name, String type, boolean isPrivate, boolean botHasAccess) {
	}

	record RoleDto(String id, String name, int colorRgb) {
	}

	record ServerTopicDto(String id, List<String> terms) {
	}
}
