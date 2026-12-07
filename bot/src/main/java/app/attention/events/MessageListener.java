package app.attention.events;

import net.dv8tion.jda.api.events.message.MessageBulkDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.springframework.stereotype.Component;

/** Gateway message events → ingestion. Guild messages only; DMs to the bot are not sources. */
@Component
class MessageListener extends ListenerAdapter {

	private final IngestService ingest;

	MessageListener(IngestService ingest) {
		this.ingest = ingest;
	}

	@Override
	public void onMessageReceived(MessageReceivedEvent event) {
		if (event.isFromGuild()) {
			ingest.onCreate(MessageMapper.from(event.getMessage(), IncomingMessage.Origin.LIVE), MessageMapper.botCanView(event.getMessage()),
					MessageMapper.isPrivate(event.getMessage()));
		}
	}

	@Override
	public void onMessageUpdate(MessageUpdateEvent event) {
		if (event.isFromGuild()) {
			ingest.onEdit(MessageMapper.from(event.getMessage(), IncomingMessage.Origin.LIVE), MessageMapper.botCanView(event.getMessage()),
					MessageMapper.isPrivate(event.getMessage()));
		}
	}

	@Override
	public void onMessageDelete(MessageDeleteEvent event) {
		if (event.isFromGuild()) {
			ingest.onDelete(event.getMessageIdLong());
		}
	}

	@Override
	public void onMessageBulkDelete(MessageBulkDeleteEvent event) {
		event.getMessageIds().forEach(id -> ingest.onDelete(Long.parseLong(id)));
	}
}
