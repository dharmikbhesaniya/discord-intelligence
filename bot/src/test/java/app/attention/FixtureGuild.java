package app.attention;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.authorization.Access;
import app.attention.authorization.MemberAccess;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The M0 fixture guild (contracts/fixtures/guild.json) as test data, including a {@link MemberAccess} that
 * applies its role-based channel visibility: the permission matrix for tests that don't connect to Discord.
 */
public final class FixtureGuild implements MemberAccess {

	public final long guildId;
	public final Map<String, Long> channels = new HashMap<>();
	public final Set<Long> includedChannels = new HashSet<>();
	public final Map<String, Long> members = new HashMap<>();
	public final Map<String, Long> roles = new HashMap<>();
	public final JsonNode json;
	private final Map<Long, Set<String>> channelRoles = new HashMap<>();
	private final Map<Long, Set<String>> memberRoles = new HashMap<>();

	public FixtureGuild() {
		try {
			json = JsonMapper.builder().build().readTree(Path.of("contracts/fixtures/guild.json").toFile());
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
		guildId = Long.parseLong(json.get("guild").get("id").asString());
		json.get("roles").properties().forEach(e -> roles.put(e.getKey(), Long.parseLong(e.getValue().asString())));
		json.get("channels").properties().forEach(e -> {
			long id = Long.parseLong(e.getValue().get("id").asString());
			channels.put(e.getKey(), id);
			if (e.getValue().get("included").asBoolean()) {
				includedChannels.add(id);
			}
			channelRoles.put(id, new HashSet<>(e.getValue().get("visible_to_roles").valueStream().map(JsonNode::asString).toList()));
		});
		json.get("members").properties().forEach(e -> {
			long id = Long.parseLong(e.getValue().get("id").asString());
			members.put(e.getKey(), id);
			memberRoles.put(id, new HashSet<>(e.getValue().get("roles").valueStream().map(JsonNode::asString).toList()));
		});
	}

	public long member(String key) {
		return members.get(key);
	}

	public long channel(String key) {
		return channels.get(key);
	}

	public JsonNode profile(String member) {
		return json.get("members").get(member).get("profile");
	}

	public List<String> optedInKeys() {
		return json.get("members").properties().stream().filter(e -> "OPTED_IN".equals(e.getValue().get("enrollment").asString()))
				.map(Map.Entry::getKey).sorted().toList();
	}

	public boolean canView(long userId, long channelId) {
		Set<String> visible = channelRoles.get(channelId);
		Set<String> mine = memberRoles.get(userId);
		return visible != null && mine != null && (visible.contains("@everyone") || mine.stream().anyMatch(visible::contains));
	}

	@Override
	public Access canView(long guildId, long userId, long channelId, Long threadId) {
		if (!memberRoles.containsKey(userId)) {
			return Access.UNKNOWN;
		}
		return canView(userId, channelId) ? Access.ALLOWED : Access.DENIED;
	}

	@Override
	public java.util.Optional<Boolean> sourcePrivate(long guildId, long channelId, Long threadId) {
		Set<String> visible = channelRoles.get(channelId);
		return guildId != this.guildId || visible == null || threadId != null ? java.util.Optional.empty()
				: java.util.Optional.of(!visible.contains("@everyone"));
	}

	@Override
	public Set<Long> roleIds(long guildId, long userId) {
		Set<Long> out = new HashSet<>();
		memberRoles.getOrDefault(userId, Set.of()).forEach(r -> out.add(roles.get(r)));
		return out;
	}
}
