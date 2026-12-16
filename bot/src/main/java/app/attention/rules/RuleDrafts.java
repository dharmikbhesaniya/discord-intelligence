package app.attention.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.profile.CustomRule;
import org.springframework.stereotype.Component;

/**
 * Proposed rules waiting for the member's Save / Edit (from "Describe in words" or "Alert me like this"). In memory,
 * bound to the member and server, gone after {@link #TTL}; nothing is saved until the member confirms.
 */
@Component
class RuleDrafts {

	static final Duration TTL = Duration.ofMinutes(15);

	private record Draft(long guildId, long userId, CustomRule rule, Instant created) {
	}

	private final Map<String, Draft> drafts = new ConcurrentHashMap<>();

	String put(long guildId, long userId, CustomRule rule) {
		Instant now = Instant.now();
		drafts.values().removeIf(d -> d.created().plus(TTL).isBefore(now));
		String key = UUID.randomUUID().toString().substring(0, 8);
		drafts.put(key, new Draft(guildId, userId, rule, now));
		return key;
	}

	/** Only the member who made the draft, in the same server, before it expires. */
	Optional<CustomRule> get(String key, long guildId, long userId) {
		Draft d = drafts.get(key);
		if (d == null || d.guildId() != guildId || d.userId() != userId || d.created().plus(TTL).isBefore(Instant.now())) {
			return Optional.empty();
		}
		return Optional.of(d.rule());
	}

	void remove(String key) {
		drafts.remove(key);
	}
}
