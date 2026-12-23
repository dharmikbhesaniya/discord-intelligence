package app.attention.web;

import java.util.List;

import app.attention.web.CommonDtos.*;

/**
 * Server admin page payloads: policy, sources, alert sharing, audit log and the requests that change them.
 * Discord snowflakes are serialized as strings for JavaScript safety.
 */
final class AdminDtos {

	private AdminDtos() {
	}

	record ShareDto(String channelId, String channelName, String roleId, String roleName) {
	}

	record AuditEntryDto(long id, String actorId, String action, String details, String at) {
	}

	record AdminPolicyDto(
			int version,
			boolean intelligenceEnabled,
			boolean allowDm,
			boolean allowModel,
			boolean allChannels,
			boolean excludePrivate,
			int contentTtlHours,
			int retentionDays,
			List<String> includedChannelIds,
			List<String> excludedChannelIds,
			SourcesDto sources) {
	}

	/** DEV-27: optional message sources, each off until an admin turns it on. */
	/** @param ageRestricted null (older clients) = unchanged */
	record SourcesDto(boolean embeds, boolean attachmentNames, boolean forumTags, boolean scheduledEvents, Boolean ageRestricted) {
	}

	record AdminWorkspaceResponse(
			String guildId,
			String guildName,
			boolean limitedMode,
			boolean modelAvailable,
			String modelNotice,
			long optedInMembers,
			long gatewayPingMs,
			long connectedServers,
			long uptimeSeconds,
			AdminPolicyDto policy,
			List<ChannelDto> channels,
			List<RoleDto> roles,
			List<String> builtInTopics,
			List<ServerTopicDto> serverTopics,
			List<ShareDto> shares,
			List<AuditEntryDto> auditLog,
			/** DEV-17: whether each configured AI service really works (never a key); null when no AI is set up. */
			String aiStatus) {
	}

	record UpdateAdminPolicyRequest(
			int version,
			boolean intelligenceEnabled,
			boolean allowDm,
			boolean allowModel,
			boolean confirmModelNotice,
			boolean allChannels,
			boolean excludePrivate,
			int retentionDays,
			int contentTtlHours,
			List<String> includedChannelIds,
			List<String> excludedChannelIds,
			SourcesDto sources) {
	}

	record UpsertServerTopicRequest(String words) {
	}

	record AddShareRequest(String channelId, String roleId) {
	}
}
