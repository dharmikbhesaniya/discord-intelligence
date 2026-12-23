package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import net.dv8tion.jda.api.entities.ScheduledEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.ScheduledEventCreateEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.ScheduledEventDeleteEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateStartTimeEvent;
import net.dv8tion.jda.api.events.guild.scheduledevent.update.ScheduledEventUpdateStatusEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** DEV-27: Discord scheduled-event gateway events → journal items (created, moved, cancelled); external events are skipped. */
class ScheduledEventListenerTests {

	static final OffsetDateTime START = OffsetDateTime.of(2026, 12, 24, 15, 0, 0, 0, ZoneOffset.UTC);

	final IngestService ingest = mock(IngestService.class);
	final ScheduledEventListener listener = new ScheduledEventListener(ingest);

	static ScheduledEvent event(boolean withChannel) {
		ScheduledEvent e = mock(ScheduledEvent.class, RETURNS_DEEP_STUBS);
		when(e.getGuild().getIdLong()).thenReturn(1L);
		when(e.getIdLong()).thenReturn(77L);
		when(e.getCreatorIdLong()).thenReturn(5L);
		when(e.getName()).thenReturn("Sprint planning");
		when(e.getDescription()).thenReturn("Plan the next sprint");
		when(e.getStartTime()).thenReturn(START);
		if (withChannel) {
			when(e.getChannel().getIdLong()).thenReturn(30L);
		}
		else {
			when(e.getChannel()).thenReturn(null);
		}
		return e;
	}

	IncomingMessage captured(boolean edit) {
		ArgumentCaptor<IncomingMessage> m = ArgumentCaptor.forClass(IncomingMessage.class);
		if (edit) {
			verify(ingest).onEdit(m.capture(), anyBoolean(), anyBoolean());
		}
		else {
			verify(ingest).onCreate(m.capture(), anyBoolean(), anyBoolean());
		}
		return m.getValue();
	}

	@Test
	void aCreatedEventBecomesAnItemInItsChannel_DEV27() {
		ScheduledEventCreateEvent create = mock(ScheduledEventCreateEvent.class);
		ScheduledEvent ev_create = event(true);
		when(create.getScheduledEvent()).thenReturn(ev_create);
		listener.onScheduledEventCreate(create);
		IncomingMessage m = captured(false);
		assertThat(m.origin()).isEqualTo(IncomingMessage.Origin.SCHEDULED_EVENT);
		assertThat(m.messageId()).isEqualTo(77L);
		assertThat(m.channelId()).isEqualTo(30L);
		assertThat(m.content()).contains("Scheduled event: Sprint planning", "Starts: 2026-12-24 15:00 UTC", "Plan the next sprint");
	}

	@Test
	void aMovedStartTimeIsAnEditThatSaysFromAndTo_DEV27() {
		ScheduledEventUpdateStartTimeEvent moved = mock(ScheduledEventUpdateStartTimeEvent.class);
		ScheduledEvent ev_moved = event(true);
		when(moved.getScheduledEvent()).thenReturn(ev_moved);
		when(moved.getOldStartTime()).thenReturn(START);
		when(moved.getNewStartTime()).thenReturn(START.plusHours(2));
		listener.onScheduledEventUpdateStartTime(moved);
		assertThat(captured(true).content()).contains("moved from 2026-12-24 15:00 UTC to 2026-12-24 17:00 UTC");
	}

	@Test
	void cancellingOrDeletingIsAnEditThatSaysCancelled_DEV27() {
		ScheduledEventUpdateStatusEvent status = mock(ScheduledEventUpdateStatusEvent.class);
		ScheduledEvent ev_status = event(true);
		when(status.getScheduledEvent()).thenReturn(ev_status);
		when(status.getNewStatus()).thenReturn(ScheduledEvent.Status.CANCELED);
		listener.onScheduledEventUpdateStatus(status);
		assertThat(captured(true).content()).contains("Scheduled event cancelled: Sprint planning");

		IngestService ingest2 = mock(IngestService.class);
		ScheduledEventDeleteEvent delete = mock(ScheduledEventDeleteEvent.class);
		ScheduledEvent ev_delete = event(true);
		when(delete.getScheduledEvent()).thenReturn(ev_delete);
		new ScheduledEventListener(ingest2).onScheduledEventDelete(delete);
		verify(ingest2).onEdit(any(IncomingMessage.class), anyBoolean(), anyBoolean());
	}

	@Test
	void startingOrEndingIsNotNews_DEV27() {
		ScheduledEventUpdateStatusEvent status = mock(ScheduledEventUpdateStatusEvent.class);
		ScheduledEvent ev_status = event(true);
		when(status.getScheduledEvent()).thenReturn(ev_status);
		when(status.getNewStatus()).thenReturn(ScheduledEvent.Status.ACTIVE);
		listener.onScheduledEventUpdateStatus(status);
		verify(ingest, never()).onEdit(any(), anyBoolean(), anyBoolean());
	}

	/** An external event (a place, no channel) has no channel to check access against, so nobody is told about it. */
	@Test
	void externalEventsAreSkipped_DEV27() {
		ScheduledEventCreateEvent create = mock(ScheduledEventCreateEvent.class);
		ScheduledEvent ev_create = event(false);
		when(create.getScheduledEvent()).thenReturn(ev_create);
		listener.onScheduledEventCreate(create);
		verify(ingest, never()).onCreate(any(), anyBoolean(), anyBoolean());
	}
}
