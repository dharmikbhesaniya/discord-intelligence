package app.attention.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Set;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.ActionComponent;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.junit.jupiter.api.Test;

class AdminCommandsTests {

	static final GuildPolicy POLICY = new GuildPolicy(1, true, false, 24, 30, 7, Set.of(10L, 11L), false);

	@Test
	void onlyMembersWithManageServerCanUseAdmin_V_CFG_01() {
		Member admin = mock(Member.class);
		when(admin.hasPermission(Permission.MANAGE_SERVER)).thenReturn(true);
		assertThat(AdminCommands.canManage(admin)).isTrue();
		assertThat(AdminCommands.canManage(mock(Member.class))).isFalse();
		assertThat(AdminCommands.canManage(null)).isFalse();
	}

	@Test
	void commandIsGuildOnlyAndHiddenFromNonAdminsByDefault() {
		var def = new AdminCommands(null, null, true, new AiConfig("none", "none", "", "", "")).definition();
		assertThat(def.getName()).isEqualTo("admin");
		assertThat(def.getContexts()).containsExactly(InteractionContextType.GUILD);
		assertThat(def.getDefaultPermissions().getPermissionsRaw()).isEqualTo(Permission.MANAGE_SERVER.getRawValue());
		assertThat(def.getSubcommands()).extracting(SubcommandData::getName).containsExactly("status", "setup", "share");
	}

	@Test
	void allChannelsModeOffersPrivateToggleAndASkipList() {
		GuildPolicy all = new GuildPolicy(1, true, true, 24, 30, 7, Set.of(), false, true, true, Set.of(12L, 13L));
		var ids = AdminCommands.setupRows(all).stream().flatMap(r -> r.getComponents().stream())
				.map(c -> ((ActionComponent) c).getCustomId()).toList();
		assertThat(ids).contains("adm:scope:7", "adm:private:7", "adm:skip:7").doesNotContain("adm:channels:7");
		assertThat(AdminCommands.setupText(all)).contains("**all** channels the bot can see, 2 skipped, private channels skipped",
				"each member only hears about channels they can see");
	}

	@Test
	void setupComponentsCarryThePolicyVersion_V_CFG_04() {
		var ids = AdminCommands.setupRows(POLICY).stream().flatMap(r -> r.getComponents().stream())
				.map(c -> ((ActionComponent) c).getCustomId()).toList();
		assertThat(ids).containsExactly("adm:enabled:7", "adm:dm:7", "adm:retention:7", "adm:scope:7", "adm:channels:7",
				"adm:src-embeds:7", "adm:src-files:7", "adm:src-tags:7", "adm:src-events:7", "adm:src-age:7");
		assertThat(AdminCommands.retentionModal(POLICY).getId()).isEqualTo("adm:retentionmodal:7");
	}

	/** DEV-27: the extra sources are listed as off, one button each turns it on (and says so after). */
	@Test
	void extraSourcesAreShownAndOneButtonEachTogglesThem_DEV27() {
		assertThat(AdminCommands.setupText(POLICY)).contains("Extra sources: embed text **off** · attachment names **off** · "
				+ "forum tags **off** · scheduled events **off** · age-restricted channels **off**");
		var on = new GuildPolicy(1, true, false, 24, 30, 7, Set.of(10L), false, false, true, Set.of(),
				new GuildPolicy.Sources(true, false, false, true));
		assertThat(AdminCommands.setupText(on)).contains("embed text **on**", "scheduled events **on**");
		var labels = AdminCommands.setupRows(on).getLast().getComponents().stream()
				.map(c -> ((net.dv8tion.jda.api.components.buttons.Button) c).getLabel()).toList();
		assertThat(labels).containsExactly("Embed text: on", "Attachment names: off", "Forum tags: off", "Scheduled events: on",
				"Age-restricted: off");
		assertThat(AdminCommands.sourcesSummary(on)).isEqualTo("embed text **on** · attachment names **off** · forum tags **off** · "
				+ "scheduled events **on** · age-restricted channels **off**");
	}

	@Test
	void onlyTextLikeChannelsCanBeSources_V_CFG_02() {
		assertThat(AdminCommands.SOURCE_TYPES).contains(ChannelType.TEXT, ChannelType.NEWS, ChannelType.FORUM, ChannelType.MEDIA)
				.doesNotContain(ChannelType.VOICE, ChannelType.STAGE, ChannelType.CATEGORY);
	}

	@Test
	void setupTextSummarisesThePolicy() {
		assertThat(AdminCommands.setupText(POLICY)).contains("Intelligence: **on**", "**2** selected", "Direct-message notifications: **off**");
	}

	@Test
	void statusReportShowsTheKeyFacts() {
		String text = new StatusReport("dev", 42, 1, Duration.ofSeconds(3725), "Acme Engineering (test)", true, "3 selected", 5).format();
		assertThat(text).contains("Acme Engineering (test)", "Intelligence: on", "Channels the bot may read: 3",
				"Members opted in: 5", "42 ms", "1h 2m 5s");
	}

	@Test
	void statusSaysWhenTheBotRunsInLimitedMode_F16() {
		assertThat(new StatusReport("dev", 1, 1, Duration.ZERO, "x", true, "1 selected", 1, true).format()).contains("Reading mode: limited", "Track this");
		assertThat(new StatusReport("dev", 1, 1, Duration.ZERO, "x", true, "1 selected", 1, false).format()).contains("Reading mode: full");
	}

	@Test
	void uptimeOverADayShowsDays() {
		assertThat(StatusReport.human(Duration.ofHours(50))).isEqualTo("2d 2h 0m");
	}

	@Test
	void aiCountsAsSetUpWhenJevOrTheChosenWriterHasItsKey_P69() {
		assertThat(new AiConfig("auto", "auto", "", "", "").configured()).isFalse();
		assertThat(new AiConfig("auto", "auto", "ts-key", "", "").configured()).as("Jev").isTrue();
		assertThat(new AiConfig("auto", "auto", "", "", "sk-openai").configured()).as("ChatGPT").isTrue();
		assertThat(new AiConfig("auto", "claude", "", "sk-ant", "").configured()).as("Claude").isTrue();
		assertThat(new AiConfig("none", "none", "ts-key", "sk-ant", "sk-openai").configured()).as("both roles off").isFalse();
		assertThat(new AiConfig("auto", "openai", "", "sk-ant", "").configured()).as("ChatGPT chosen, only a Claude key").isFalse();
	}

	@Test
	void theAiNoticeNamesOnlyTheModelsThisBotUses_P69() {
		assertThat(AiSetup.writerName("auto", "sk-ant", "sk-openai")).isEqualTo("Claude (Anthropic)");
		assertThat(AiSetup.writerName("auto", "", "sk-openai")).isEqualTo("ChatGPT (OpenAI)");
		assertThat(AiSetup.writerName("none", "sk-ant", "")).isNull();
		assertThat(AdminCommands.notice(true, "ChatGPT (OpenAI)")).contains("TypeSafe Jev", "ChatGPT (OpenAI)", "Sent:", "Never sent:", "close")
				.doesNotContain("Claude", "can't send a DM on its own");
		assertThat(AdminCommands.notice(false, "Claude (Anthropic)")).contains("Claude (Anthropic)", "Never sent:").doesNotContain("Jev", "ChatGPT");
		assertThat(AdminCommands.notice(true, null)).contains("TypeSafe Jev").doesNotContain("Claude", "ChatGPT");
	}

	/** DEV-17: /admin status says whether each AI service really works (never a key). */
	@Test
	void statusShowsWhetherTheAiServicesWork_DEV17() {
		String text = new StatusReport("dev", 1, 1, Duration.ZERO, "x", true, "1 selected", 1, false,
				"Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone · ChatGPT (gpt-6-luna): working").format();
		assertThat(text).contains("AI: Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone · ChatGPT (gpt-6-luna): working");
		assertThat(new StatusReport("dev", 1, 1, Duration.ZERO, "x", true, "1 selected", 1, false).format()).doesNotContain("AI:");
	}
}
