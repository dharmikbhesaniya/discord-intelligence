package app.attention.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import org.junit.jupiter.api.Test;

class AdminCommandsTests {

	@Test
	void onlyMembersWithManageServerCanUseAdmin() {
		Member admin = mock(Member.class);
		when(admin.hasPermission(Permission.MANAGE_SERVER)).thenReturn(true);
		Member member = mock(Member.class);

		assertThat(AdminCommands.canManage(admin)).isTrue();
		assertThat(AdminCommands.canManage(member)).isFalse();
		assertThat(AdminCommands.canManage(null)).isFalse();
	}

	@Test
	void commandIsGuildOnlyAndHiddenFromNonAdminsByDefault() {
		var def = new AdminCommands().definition();
		assertThat(def.getName()).isEqualTo("admin");
		assertThat(def.getContexts()).containsExactly(InteractionContextType.GUILD);
		assertThat(def.getDefaultPermissions().getPermissionsRaw()).isEqualTo(Permission.MANAGE_SERVER.getRawValue());
		assertThat(def.getSubcommands()).extracting("name").containsExactly("status");
	}

	@Test
	void statusReportShowsTheKeyFacts() {
		String text = new StatusReport("dev", 42, 1, Duration.ofSeconds(3725), "Acme Engineering (test)").format();
		assertThat(text).contains("Acme Engineering (test)", "42 ms", "Connected servers: 1", "1h 2m 5s");
	}

	@Test
	void uptimeOverADayShowsDays() {
		assertThat(StatusReport.human(Duration.ofHours(50))).isEqualTo("2d 2h 0m");
	}
}
