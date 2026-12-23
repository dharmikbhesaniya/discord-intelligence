package app.attention.events;

import net.dv8tion.jda.api.entities.ScheduledEvent;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.guild.scheduledevent.ScheduledEventCreateEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.ScheduledEventDeleteEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateDescriptionEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateNameEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateStartTimeEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateStatusEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.springframework.stereotype.Component;

/**
 * DEV-27: a server's scheduled events → ingestion, as items in the event's channel. Ingestion drops them unless the server's
 * admin turned scheduled events on. Starting or ending isn't news; external events (no channel) are skipped.
 */
@Component
class ScheduledEventListener extends ListenerAdapter {

	private final IngestService ingest;

	ScheduledEventListener(IngestService ingest) {
		this.ingest = ingest;
	}

	@Override
	public void onScheduledEventCreate(ScheduledEventCreateEvent event) {
		info(event.getScheduledEvent()).ifPresent(i -> ingest.onCreate(ScheduledEvents.created(i), canView(event.getScheduledEvent()),
				isPrivate(event.getScheduledEvent())));
	}

	@Override
	public void onScheduledEventUpdateStartTime(ScheduledEventUpdateStartTimeEvent event) {
		info(event.getScheduledEvent()).ifPresent(i -> edit(event.getScheduledEvent(),
				ScheduledEvents.changed(i, event.getOldStartTime(), event.getNewStartTime())));
	}

	@Override
	public void onScheduledEventUpdateName(ScheduledEventUpdateNameEvent event) {
		info(event.getScheduledEvent()).ifPresent(i -> edit(event.getScheduledEvent(), ScheduledEvents.updated(i)));
	}

	@Override
	public void onScheduledEventUpdateDescription(ScheduledEventUpdateDescriptionEvent event) {
		info(event.getScheduledEvent()).ifPresent(i -> edit(event.getScheduledEvent(), ScheduledEvents.updated(i)));
	}

	@Override
	public void onScheduledEventUpdateStatus(ScheduledEventUpdateStatusEvent event) {
		if (event.getNewStatus() == ScheduledEvent.Status.CANCELED) {
			info(event.getScheduledEvent()).ifPresent(i -> edit(event.getScheduledEvent(), ScheduledEvents.cancelled(i)));
		}
	}

	@Override
	public void onScheduledEventDelete(ScheduledEventDeleteEvent event) {
		info(event.getScheduledEvent()).ifPresent(i -> edit(event.getScheduledEvent(), ScheduledEvents.cancelled(i)));
	}

	private void edit(ScheduledEvent e, IncomingMessage m) {
		ingest.onEdit(m, canView(e), isPrivate(e));
	}

	static java.util.Optional<ScheduledEvents.Info> info(ScheduledEvent e) {
		if (e == null || e.getChannel() == null) {
			return java.util.Optional.empty();                                 // external: no channel to check access against
		}
		return java.util.Optional.of(new ScheduledEvents.Info(e.getGuild().getIdLong(), e.getIdLong(), e.getChannel().getIdLong(),
				e.getCreatorIdLong(), e.getName(), e.getDescription(), e.getStartTime(),
				e.getChannel() instanceof net.dv8tion.jda.api.entities.channel.attribute.IAgeRestrictedChannel a && a.isNSFW()));
	}

	private static boolean canView(ScheduledEvent e) {
		try {
			return e.getGuild().getSelfMember().hasAccess((GuildChannel) e.getChannel());
		}
		catch (RuntimeException ex) {
			return false;
		}
	}

	private static boolean isPrivate(ScheduledEvent e) {
		try {
			return MessageMapper.isPrivate((GuildChannel) e.getChannel());
		}
		catch (RuntimeException ex) {
			return true;
		}
	}
}
