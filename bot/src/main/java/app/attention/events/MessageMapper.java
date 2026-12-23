package app.attention.events;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import net.dv8tion.jda.api.entities.EmbedType;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.MessageType;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.forums.ForumTag;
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
				msg.getAttachments().size(), msg.getEmbeds().size(), msg.getStickers().size(), origin, extras(msg));
	}

	/**
	 * DEV-27: what else the message carries. Only rich embeds (what bots and webhooks post; link previews are third-party page
	 * metadata and are left out), attachment file names (never contents) and a forum post's tags. Used only for servers whose
	 * admin turned that source on.
	 */
	static IncomingMessage.Extras extras(Message msg) {
		List<String> embeds = msg.getEmbeds().stream().filter(e -> e.getType() == EmbedType.RICH).map(MessageMapper::embedText)
				.filter(t -> !t.isBlank()).toList();
		List<String> files = msg.getAttachments().stream().map(Message.Attachment::getFileName).filter(n -> n != null && !n.isBlank()).toList();
		List<String> tags = List.of();
		if (msg.getChannel().getType().isThread()) {
			ThreadChannel thread = msg.getChannel().asThreadChannel();
			if (thread.getParentChannel().getType() == ChannelType.FORUM) {
				tags = thread.getAppliedTags().stream().map(ForumTag::getName).toList();
			}
		}
		return new IncomingMessage.Extras(embeds, files, tags, ageRestricted(msg));
	}

	/** The channel (a thread: its parent) is age-restricted (NSFW). */
	static boolean ageRestricted(Message msg) {
		var channel = msg.getChannel().getType().isThread() ? msg.getChannel().asThreadChannel().getParentChannel() : msg.getChannel();
		return channel instanceof net.dv8tion.jda.api.entities.channel.attribute.IAgeRestrictedChannel a && a.isNSFW();
	}

	static String embedText(MessageEmbed e) {
		List<String> parts = new java.util.ArrayList<>();
		if (e.getTitle() != null) parts.add(e.getTitle());
		if (e.getDescription() != null) parts.add(e.getDescription());
		for (MessageEmbed.Field f : e.getFields()) {
			parts.add((f.getName() == null ? "" : f.getName() + ": ") + (f.getValue() == null ? "" : f.getValue()));
		}
		if (e.getFooter() != null && e.getFooter().getText() != null) parts.add(e.getFooter().getText());
		return String.join("\n", parts).strip();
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
