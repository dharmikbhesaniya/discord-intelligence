package app.attention.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.ThreadMember;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.unions.IThreadContainerUnion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** Our fail-closed rules around JDA's permission state (JDA computes role/overwrite permissions itself). */
class JdaMemberAccessTests {

	JDA jda = mock(JDA.class);
	Guild guild = mock(Guild.class);
	Member member = mock(Member.class);
	TextChannel channel = mock(TextChannel.class);
	ThreadChannel thread = mock(ThreadChannel.class);
	IThreadContainerUnion parent = mock(IThreadContainerUnion.class);
	JdaMemberAccess access;

	@BeforeEach
	void setUp() {
		StaticListableBeanFactory beans = new StaticListableBeanFactory();
		beans.addBean("jda", jda);
		access = new JdaMemberAccess(beans.getBeanProvider(JDA.class));
		when(jda.getGuildById(1L)).thenReturn(guild);
		when(guild.getMemberById(2L)).thenReturn(member);
		when(guild.getGuildChannelById(3L)).thenReturn(channel);
		when(guild.getThreadChannelById(4L)).thenReturn(thread);
		when(thread.getParentChannel()).thenReturn(parent);
	}

	@Test
	void allowedWhenTheMemberCanViewTheChannel() {
		when(member.hasAccess(channel)).thenReturn(true);
		assertThat(access.canView(1, 2, 3, null)).isEqualTo(Access.ALLOWED);
	}

	@Test
	void deniedWithoutViewPermission_V_AUTH_02() {
		assertThat(access.canView(1, 2, 3, null)).isEqualTo(Access.DENIED);
	}

	@Test
	void unknownWhenTheMemberIsNotCachedOrJdaIsOff_V_AUTH_04() {
		assertThat(access.canView(1, 99, 3, null)).isEqualTo(Access.UNKNOWN);
		assertThat(new JdaMemberAccess(new StaticListableBeanFactory().getBeanProvider(JDA.class)).canView(1, 2, 3, null))
				.isEqualTo(Access.UNKNOWN);
	}

	@Test
	void deletedChannelIsDenied() {
		assertThat(access.canView(1, 2, 77, null)).isEqualTo(Access.DENIED);
	}

	@Test
	void publicThreadFollowsTheParent() {
		when(member.hasAccess(thread)).thenReturn(true);
		when(thread.isPublic()).thenReturn(true);
		assertThat(access.canView(1, 2, 3, 4L)).isEqualTo(Access.ALLOWED);
	}

	@Test
	void privateThreadNeedsMembershipEvenWithViewPermission_V_AUTH_03() {
		when(member.hasAccess(thread)).thenReturn(true);
		when(thread.isPublic()).thenReturn(false);
		assertThat(access.canView(1, 2, 3, 4L)).as("not a thread member").isEqualTo(Access.UNKNOWN);

		when(thread.getThreadMemberById(2L)).thenReturn(mock(ThreadMember.class));
		assertThat(access.canView(1, 2, 3, 4L)).isEqualTo(Access.ALLOWED);
	}

	@Test
	void privateThreadAllowedForThreadManagers() {
		when(member.hasAccess(thread)).thenReturn(true);
		when(thread.isPublic()).thenReturn(false);
		when(member.hasPermission(parent, Permission.MANAGE_THREADS)).thenReturn(true);
		assertThat(access.canView(1, 2, 3, 4L)).isEqualTo(Access.ALLOWED);
	}
}
