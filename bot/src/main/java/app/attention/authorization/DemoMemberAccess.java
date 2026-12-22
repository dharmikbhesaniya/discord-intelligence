package app.attention.authorization;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Demo-profile permission matrix matching {@code DemoWebEnvironment} when running without Discord. */
@Component
@Primary
@Profile("demo")
class DemoMemberAccess implements MemberAccess {

	static final long ACME_GUILD = 900_001L;
	static final long DESIGN_GUILD = 900_002L;

	static final long OWNER_ID = 1001L;
	static final long MEMBER_ID = 1002L;
	static final long NEW_USER_ID = 1003L;

	static final long CH_GENERAL = 910_001L;
	static final long CH_INCIDENTS = 910_002L;
	static final long CH_DEPLOYMENTS = 910_003L;
	static final long CH_EXEC_PRIVATE = 910_004L;
	static final long CH_RESTRICTED = 910_005L;

	static final long CH_DESIGN = 911_001L;
	static final long CH_ROADMAP = 911_002L;
	static final long CH_ANNOUNCE = 911_003L;

	static final long ROLE_BACKEND = 920_001L;
	static final long ROLE_QA = 920_002L;
	static final long ROLE_LEADERSHIP = 920_003L;

	private static final Map<Long, String> CHANNEL_NAMES = Map.of(
			CH_GENERAL, "general",
			CH_INCIDENTS, "incidents",
			CH_DEPLOYMENTS, "deployments",
			CH_EXEC_PRIVATE, "exec-private",
			CH_RESTRICTED, "restricted-audit",
			CH_DESIGN, "design-critique",
			CH_ROADMAP, "product-roadmap",
			CH_ANNOUNCE, "announcements");

	@Override
	public Access canView(long guildId, long userId, long channelId, Long threadId) {
		if (guildId == ACME_GUILD) {
			if (userId == OWNER_ID) {
				return Access.ALLOWED;
			}
			if (userId == MEMBER_ID) {
				return Set.of(CH_GENERAL, CH_INCIDENTS, CH_DEPLOYMENTS, CH_RESTRICTED).contains(channelId)
						? Access.ALLOWED
						: Access.DENIED;
			}
			if (userId == NEW_USER_ID) {
				return Set.of(CH_GENERAL, CH_DEPLOYMENTS).contains(channelId) ? Access.ALLOWED : Access.DENIED;
			}
		}
		if (guildId == DESIGN_GUILD) {
			if (userId == OWNER_ID) {
				return Access.ALLOWED;
			}
			if (userId == MEMBER_ID) {
				return Set.of(CH_DESIGN, CH_ANNOUNCE).contains(channelId) ? Access.ALLOWED : Access.DENIED;
			}
		}
		return Access.UNKNOWN;
	}

	@Override
	public Set<Long> roleIds(long guildId, long userId) {
		if (guildId != ACME_GUILD) {
			return Set.of();
		}
		if (userId == OWNER_ID) {
			return Set.of(ROLE_BACKEND, ROLE_LEADERSHIP);
		}
		if (userId == MEMBER_ID) {
			return Set.of(ROLE_BACKEND);
		}
		return Set.of();
	}

	@Override
	public Optional<Boolean> sourcePrivate(long guildId, long channelId, Long threadId) {
		if (threadId != null || !CHANNEL_NAMES.containsKey(channelId)) return Optional.empty();
		return Optional.of(channelId == CH_EXEC_PRIVATE || channelId == CH_RESTRICTED || channelId == CH_ROADMAP);
	}

	@Override
	public Optional<String> channelName(long guildId, long channelId) {
		return Optional.ofNullable(CHANNEL_NAMES.get(channelId));
	}
}
