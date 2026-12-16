package app.attention.web;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.discordadapter.UserError;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;
import org.springframework.stereotype.Component;

/** Shared live authorization and snowflake parsing helpers for web dashboard services. */
@Component
class WebAccessGuard {

	private final GuildService guilds;
	private final DiscordDirectory directory;

	WebAccessGuard(GuildService guilds, DiscordDirectory directory) {
		this.guilds = guilds;
		this.directory = directory;
	}

	GuildPolicy requireActivePolicy(long guildId) {
		return guilds.activePolicy(guildId)
				.orElseThrow(() -> new WebExceptions.NotFoundException("Bot is not active in this server."));
	}

	MemberSnapshot requireMember(long guildId, long userId) {
		return directory.member(guildId, userId)
				.orElseThrow(() -> new WebExceptions.ForbiddenException("You are not a member of this server."));
	}

	MemberSnapshot requireManager(long guildId, long userId) {
		MemberSnapshot member = requireMember(guildId, userId);
		if (!member.canManageServer()) {
			throw new WebExceptions.ForbiddenException("Manage Server permission is required for server settings.");
		}
		return member;
	}

	static Map<Long, String> channelNames(GuildSnapshot snapshot) {
		Map<Long, String> out = new HashMap<>();
		if (snapshot != null) {
			snapshot.channels().forEach(c -> out.put(c.id(), c.name()));
		}
		return out;
	}

	static Set<Long> parseSnowflakes(List<String> rawIds, String field) {
		Set<Long> ids = new LinkedHashSet<>();
		if (rawIds != null) {
			for (String raw : rawIds) {
				ids.add(parseSnowflake(raw, field));
			}
		}
		return ids;
	}

	static long parseSnowflake(String raw, String field) {
		if (raw == null || raw.isBlank()) {
			throw new UserError(field + " id is required.");
		}
		try {
			long id = Long.parseLong(raw.strip());
			if (id <= 0) {
				throw new UserError(field + " id must be positive.");
			}
			return id;
		}
		catch (NumberFormatException e) {
			throw new UserError(field + " id must be a valid numeric Discord ID.");
		}
	}
}
