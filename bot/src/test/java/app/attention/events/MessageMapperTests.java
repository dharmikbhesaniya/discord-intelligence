package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageType;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import org.junit.jupiter.api.Test;

class MessageMapperTests {

	private static Message message(ChannelType channelType, MessageType type, boolean webhook) {
		Message m = mock(Message.class, RETURNS_DEEP_STUBS);
		when(m.getGuild().getIdLong()).thenReturn(1L);
		when(m.getIdLong()).thenReturn(10L);
		when(m.getAuthor().getIdLong()).thenReturn(20L);
		when(m.getAuthor().isBot()).thenReturn(webhook);
		when(m.isWebhookMessage()).thenReturn(webhook);
		when(m.getType()).thenReturn(type);
		when(m.getTimeCreated()).thenReturn(OffsetDateTime.parse("2026-12-07T08:00:00Z"));
		when(m.getContentRaw()).thenReturn("Redis is down");
		when(m.getMentions().getUsers()).thenReturn(List.of());
		when(m.getMentions().getRoles()).thenReturn(List.of());
		when(m.getMessageReference()).thenReturn(null);
		when(m.getEmbeds()).thenReturn(List.of());
		when(m.getAttachments()).thenReturn(List.of());
		when(m.getChannel().getType()).thenReturn(channelType);
		when(m.getChannel().getIdLong()).thenReturn(30L);
		when(m.getChannel().asThreadChannel().getIdLong()).thenReturn(31L);
		when(m.getChannel().asThreadChannel().getParentChannel().getIdLong()).thenReturn(30L);
		return m;
	}

	@Test
	void plainChannelMessage() {
		IncomingMessage in = MessageMapper.from(message(ChannelType.TEXT, MessageType.DEFAULT, false), IncomingMessage.Origin.LIVE);
		assertThat(in.channelId()).isEqualTo(30L);
		assertThat(in.threadId()).isNull();
		assertThat(in.systemMessage()).isFalse();
		assertThat(in.webhookId()).isNull();
		assertThat(in.content()).isEqualTo("Redis is down");
	}

	@Test
	void threadMessageUsesParentAsChannel() {
		IncomingMessage in = MessageMapper.from(message(ChannelType.GUILD_PUBLIC_THREAD, MessageType.INLINE_REPLY, false),
				IncomingMessage.Origin.LIVE);
		assertThat(in.channelId()).isEqualTo(30L);
		assertThat(in.threadId()).isEqualTo(31L);
		assertThat(in.sourceChannelId()).isEqualTo(31L);
	}

	@Test
	void privateThreadInPublicParentIsPrivate() {
		Message m = message(ChannelType.GUILD_PRIVATE_THREAD, MessageType.DEFAULT, false);
		var thread = m.getChannel().asThreadChannel();
		when(thread.isPublic()).thenReturn(false);
		when(thread.getParentChannel().getGuild().getPublicRole().hasAccess(thread.getParentChannel())).thenReturn(true);
		assertThat(MessageMapper.isPrivate(m)).isTrue();
	}

	@Test
	void publicThreadInPublicParentIsPublic() {
		Message m = message(ChannelType.GUILD_PUBLIC_THREAD, MessageType.DEFAULT, false);
		var thread = m.getChannel().asThreadChannel();
		when(thread.isPublic()).thenReturn(true);
		when(thread.getParentChannel().getGuild().getPublicRole().hasAccess(thread.getParentChannel())).thenReturn(true);
		assertThat(MessageMapper.isPrivate(m)).isFalse();
	}

	@Test
	void publicThreadInRestrictedParentIsPrivate() {
		Message m = message(ChannelType.GUILD_PUBLIC_THREAD, MessageType.DEFAULT, false);
		var thread = m.getChannel().asThreadChannel();
		when(thread.isPublic()).thenReturn(true);
		when(thread.getParentChannel().getGuild().getPublicRole().hasAccess(thread.getParentChannel())).thenReturn(false);
		assertThat(MessageMapper.isPrivate(m)).isTrue();
	}

	@Test
	void privateThreadPrivacyIsAppliedToAllChannelScope() {
		Message m = message(ChannelType.GUILD_PRIVATE_THREAD, MessageType.DEFAULT, false);
		when(m.getChannel().asThreadChannel().isPublic()).thenReturn(false);
		var incoming = MessageMapper.from(m, IncomingMessage.Origin.LIVE);
		var skipPrivate = new app.attention.guild.GuildPolicy(1, true, true, 24, 30, 1,
				java.util.Set.of(), false, true, true, java.util.Set.of());
		var includePrivate = new app.attention.guild.GuildPolicy(1, true, true, 24, 30, 1,
				java.util.Set.of(), false, true, false, java.util.Set.of());
		assertThat(skipPrivate.reads(incoming.channelId(), MessageMapper.isPrivate(m))).isFalse();
		assertThat(includePrivate.reads(incoming.channelId(), MessageMapper.isPrivate(m))).isTrue();
	}

	@Test
	void webhookAndSystemMessagesAreFlagged() {
		IncomingMessage hook = MessageMapper.from(message(ChannelType.TEXT, MessageType.DEFAULT, true), IncomingMessage.Origin.LIVE);
		assertThat(hook.webhookId()).isEqualTo(20L);
		IncomingMessage join = MessageMapper.from(message(ChannelType.TEXT, MessageType.GUILD_MEMBER_JOIN, false), IncomingMessage.Origin.LIVE);
		assertThat(join.systemMessage()).isTrue();
	}

	/** DEV-27: rich embeds' text (never link previews), attachment file names and a forum post's tags are carried along. */
	@Test
	void extrasCarryRichEmbedsFileNamesAndForumTags_DEV27() {
		Message m = message(ChannelType.GUILD_PUBLIC_THREAD, MessageType.DEFAULT, false);
		net.dv8tion.jda.api.entities.MessageEmbed alert = mock(net.dv8tion.jda.api.entities.MessageEmbed.class, RETURNS_DEEP_STUBS);
		when(alert.getType()).thenReturn(net.dv8tion.jda.api.entities.EmbedType.RICH);
		when(alert.getTitle()).thenReturn("[FIRING] Redis down");
		when(alert.getDescription()).thenReturn("checkout API returning 500 errors");
		when(alert.getFields()).thenReturn(List.of(new net.dv8tion.jda.api.entities.MessageEmbed.Field("severity", "sev1", true)));
		when(alert.getFooter().getText()).thenReturn("Grafana");
		net.dv8tion.jda.api.entities.MessageEmbed preview = mock(net.dv8tion.jda.api.entities.MessageEmbed.class, RETURNS_DEEP_STUBS);
		when(preview.getType()).thenReturn(net.dv8tion.jda.api.entities.EmbedType.LINK);
		when(preview.getTitle()).thenReturn("Some web page");
		when(m.getEmbeds()).thenReturn(List.of(alert, preview));
		Message.Attachment file = mock(Message.Attachment.class);
		when(file.getFileName()).thenReturn("redis-postmortem.pdf");
		when(m.getAttachments()).thenReturn(List.of(file));
		var thread = m.getChannel().asThreadChannel();
		when(thread.getParentChannel().getType()).thenReturn(ChannelType.FORUM);
		net.dv8tion.jda.api.entities.channel.forums.ForumTag tag = mock(net.dv8tion.jda.api.entities.channel.forums.ForumTag.class);
		when(tag.getName()).thenReturn("Bug");
		when(thread.getAppliedTags()).thenReturn(List.of(tag));

		IncomingMessage.Extras x = MessageMapper.from(m, IncomingMessage.Origin.LIVE).extras();
		assertThat(x.embedTexts()).singleElement().satisfies(t -> assertThat(t)
				.contains("[FIRING] Redis down", "checkout API returning 500 errors", "severity: sev1", "Grafana")
				.doesNotContain("Some web page"));
		assertThat(x.attachmentNames()).containsExactly("redis-postmortem.pdf");
		assertThat(x.forumTags()).containsExactly("Bug");
	}
}
