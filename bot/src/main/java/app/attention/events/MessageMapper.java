package app.attention.events;

import java.util.EnumSet;
import java.util.Set;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageType;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;

/** JDA → {@link IncomingMessage}. Kept tiny; everything after this works without JDA. */
final class MessageMapper {

	/** V-ING-02: only normal messages and replies are conversation. */
	static final Set<MessageType> CONVERSATION = EnumSet.of(MessageType.DEFAULT, MessageType.INLINE_REPLY);

	private MessageMapper() {
	}

	static IncomingMessage from(Message msg, IncomingMessage.Origin origin) {
		long channelId;
		Long threadId = null;
		if (msg.getChannel().getType().isThread()) {
			ThreadChannel thread = msg.getChannel().asThreadChannel();
			channelId = thread.getParentChannel().getIdLong();
			threadId = thread.getIdLong();
		}
		else {
			channelId = msg.getChannel().getIdLong();
		}
		return new IncomingMessage(msg.getGuild().getIdLong(), channelId, threadId, msg.getIdLong(), msg.getAuthor().getIdLong(),
				msg.getAuthor().isBot(), msg.isWebhookMessage() ? msg.getAuthor().getIdLong() : null,
				!CONVERSATION.contains(msg.getType()), msg.getTimeCreated(), msg.getTimeEdited(), msg.getContentRaw(),
				msg.getMentions().getUsers().stream().map(u -> u.getIdLong()).toList(),
				msg.getMentions().getRoles().stream().map(r -> r.getIdLong()).toList(),
				msg.getMentions().mentionsEveryone(),
				msg.getMessageReference() == null ? null : msg.getMessageReference().getMessageIdLong(),
				msg.getAttachments().size(), msg.getEmbeds().size(), msg.getStickers().size(), origin);
	}

	/** Private threads remain private even when @everyone can view their parent. */
	static boolean isPrivate(Message msg) {
		return isPrivate(msg.getChannel().getType().isThread() ? msg.getChannel().asThreadChannel()
				: (GuildChannel) msg.getChannel());
	}

	static boolean isPrivate(GuildChannel channel) {
		if (channel instanceof ThreadChannel thread) {
			return !thread.isPublic() || isPrivate(thread.getParentChannel());
		}
		return !channel.getGuild().getPublicRole().hasAccess(channel);
	}

	/** V-ING-05: can the bot itself see where this message was posted? */
	static boolean botCanView(Message msg) {
		return msg.getGuild().getSelfMember().hasAccess((GuildChannel) msg.getChannel());
	}
}
