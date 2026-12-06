package app.attention.enrollment;

import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.springframework.stereotype.Component;

/** F7: a member who leaves the server is no longer processed. */
@Component
class EnrollmentLifecycleListener extends ListenerAdapter {

	private final EnrollmentService enrollments;

	EnrollmentLifecycleListener(EnrollmentService enrollments) {
		this.enrollments = enrollments;
	}

	@Override
	public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
		enrollments.memberLeft(event.getGuild().getIdLong(), event.getUser().getIdLong());
	}
}
