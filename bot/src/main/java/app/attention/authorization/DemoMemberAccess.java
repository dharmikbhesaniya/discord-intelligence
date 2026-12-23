package app.attention.authorization;

import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import static app.attention.authorization.DemoIds.*;

/** Demo-profile permission matrix matching {@code DemoWebEnvironment} when running without Discord. */
@Component
@Primary
@Profile("demo")
class DemoMemberAccess implements MemberAccess {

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
