package app.attention.web;

import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildService;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;
import org.springframework.stereotype.Component;

/** Access checks and names shared by the member dashboard services. */
@Component
class MemberChecks {

	private final WebAccessGuard guard;
	private final EnrollmentService enrollments;
	private final GuildService guilds;
	private final DiscordDirectory directory;

	MemberChecks(WebAccessGuard guard, EnrollmentService enrollments, GuildService guilds, DiscordDirectory directory) {
		this.guard = guard;
		this.enrollments = enrollments;
		this.guilds = guilds;
		this.directory = directory;
	}

	/** The caller must still be in the server and opted in there. */
	MemberSnapshot requireMemberEnrolled(long guildId, long userId) {
		MemberSnapshot member = guard.requireMember(guildId, userId);
		enrollments.requireEnrolled(guildId, userId);
		return member;
	}

	String serverName(long guildId) {
		return directory.guild(guildId).map(GuildSnapshot::name).or(() -> guilds.name(guildId)).orElse("Server " + guildId);
	}
}
