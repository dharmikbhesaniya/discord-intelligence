package app.attention.guild;

import net.dv8tion.jda.api.events.channel.ChannelDeleteEvent;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildLeaveEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.springframework.stereotype.Component;

/** Keeps the guild table in step with Discord (F1 install, F13 removal). */
@Component
class GuildLifecycleListener extends ListenerAdapter {

	private final GuildService guilds;

	GuildLifecycleListener(GuildService guilds) {
		this.guilds = guilds;
	}

	@Override
	public void onGuildReady(GuildReadyEvent event) {
		guilds.installed(event.getGuild().getIdLong(), event.getGuild().getName());
	}

	@Override
	public void onGuildJoin(GuildJoinEvent event) {
		guilds.installed(event.getGuild().getIdLong(), event.getGuild().getName());
	}

	@Override
	public void onGuildLeave(GuildLeaveEvent event) {
		guilds.removed(event.getGuild().getIdLong());
	}

	@Override
	public void onChannelDelete(ChannelDeleteEvent event) {
		if (event.isFromGuild()) {
			guilds.channelDeleted(event.getGuild().getIdLong(), event.getChannel().getIdLong());
		}
	}
}
