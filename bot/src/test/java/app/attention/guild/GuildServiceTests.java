package app.attention.guild;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.discordadapter.UserError;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class GuildServiceTests {

	static final long GUILD = 900000000000000001L;
	static final long ADMIN = 900000000000000305L;

	@Autowired
	GuildService guilds;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		guilds.installed(GUILD, "Acme Engineering (test)");
	}

	@Test
	void installCreatesSafeDefaultsAndIsIdempotent() {
		guilds.installed(GUILD, "Acme Engineering (test)");
		GuildPolicy p = guilds.policy(GUILD);
		assertThat(p.intelligenceEnabled()).as("off until an admin enables it").isFalse();
		assertThat(p.allowDm()).isTrue();
		assertThat(p.contentTtlHours()).isEqualTo(24);
		assertThat(p.retentionDays()).isEqualTo(30);
		assertThat(p.version()).isEqualTo(1);
		assertThat(p.includedChannels()).isEmpty();
		assertThat(count(jdbc, "select count(*) from audit_log where action = 'GUILD_INSTALLED'")).isEqualTo(1);
	}

	@Test
	void enablingBumpsVersionAndIsAudited() {
		GuildPolicy p = guilds.setIntelligenceEnabled(GUILD, ADMIN, 1, true);
		assertThat(p.intelligenceEnabled()).isTrue();
		assertThat(p.version()).isEqualTo(2);
		assertThat(guilds.isEnabled(GUILD)).isTrue();
		assertThat(count(jdbc, "select count(*) from audit_log where action = 'POLICY_UPDATED' and actor_id = ?", ADMIN)).isEqualTo(1);
	}

	/** DEV-27: every new source (embed text, attachment names, forum tags, scheduled events) is off until an admin turns it on. */
	@Test
	void newSourcesAreOffUntilAnAdminTurnsThemOn_DEV27() {
		assertThat(guilds.policy(GUILD).sources()).isEqualTo(GuildPolicy.Sources.NONE);
		GuildPolicy p = guilds.setSources(GUILD, ADMIN, 1, new GuildPolicy.Sources(true, false, true, false));
		assertThat(p.sources()).isEqualTo(new GuildPolicy.Sources(true, false, true, false));
		assertThat(p.version()).isEqualTo(2);
		assertThat(count(jdbc, "select count(*) from audit_log where action = 'POLICY_UPDATED' and details::text like '%read_embeds%'"))
				.isEqualTo(1);
		assertThatThrownBy(() -> guilds.setSources(GUILD, ADMIN, 1, GuildPolicy.Sources.NONE)).as("stale version")
				.isInstanceOf(app.attention.discordadapter.UserError.class);
		assertThat(guilds.policy(GUILD).readsSource(42L, false, "SCHEDULED_EVENT")).as("events: the switch is the scope").isFalse();
		guilds.setSources(GUILD, ADMIN, 2, new GuildPolicy.Sources(false, false, false, true));
		assertThat(guilds.policy(GUILD).readsSource(42L, false, "SCHEDULED_EVENT")).isTrue();
		assertThat(guilds.policy(GUILD).readsSource(42L, false, "LIVE")).as("messages: the channel scope as before").isFalse();
	}

	@Test
	void staleVersionIsRejected_V_CFG_04() {
		guilds.setAllowDm(GUILD, ADMIN, 1, false);
		assertThatThrownBy(() -> guilds.setIntelligenceEnabled(GUILD, ADMIN, 1, true))
				.isInstanceOf(UserError.class).hasMessage(GuildService.STALE);
		assertThat(guilds.policy(GUILD).intelligenceEnabled()).isFalse();
	}

	@Test
	void retentionRangesAreChecked_V_CFG_03() {
		assertThatThrownBy(() -> guilds.setRetention(GUILD, ADMIN, 1, 366, 24)).isInstanceOf(UserError.class);
		assertThatThrownBy(() -> guilds.setRetention(GUILD, ADMIN, 1, 30, 73)).isInstanceOf(UserError.class);
		GuildPolicy p = guilds.setRetention(GUILD, ADMIN, 1, 0, 0);
		assertThat(p.retentionDays()).isZero();
		assertThat(p.contentTtlHours()).isZero();
	}

	@Test
	void includedChannelsAreReplacedAndCapped() {
		guilds.setIncludedChannels(GUILD, ADMIN, 1, Set.of(1L, 2L, 3L));
		GuildPolicy p = guilds.setIncludedChannels(GUILD, ADMIN, 2, Set.of(3L, 4L));
		assertThat(p.includedChannels()).containsExactlyInAnyOrder(3L, 4L);

		Set<Long> tooMany = new java.util.HashSet<>();
		for (long i = 0; i < 26; i++) {
			tooMany.add(i);
		}
		assertThatThrownBy(() -> guilds.setIncludedChannels(GUILD, ADMIN, 3, tooMany)).isInstanceOf(UserError.class);
	}

	@Test
	void deletedChannelIsForgotten() {
		guilds.setIncludedChannels(GUILD, ADMIN, 1, Set.of(1L, 2L));
		guilds.channelDeleted(GUILD, 1L);
		assertThat(guilds.policy(GUILD).includedChannels()).containsExactly(2L);
	}

	@Test
	void removalDisablesTheServer() {
		guilds.setIntelligenceEnabled(GUILD, ADMIN, 1, true);
		guilds.removed(GUILD);
		assertThat(guilds.isEnabled(GUILD)).isFalse();
		assertThatThrownBy(() -> guilds.policy(GUILD)).isInstanceOf(UserError.class);

		guilds.installed(GUILD, "Acme Engineering (test)");
		assertThat(guilds.isEnabled(GUILD)).as("re-install keeps intelligence off until re-enabled").isFalse();
	}

	@Test
	void everyChangeIsAudited_V_CFG_06() {
		guilds.setIntelligenceEnabled(GUILD, ADMIN, 1, true);
		guilds.setAllowDm(GUILD, ADMIN, 2, false);
		guilds.setRetention(GUILD, ADMIN, 3, 10, 12);
		guilds.setIncludedChannels(GUILD, ADMIN, 4, Set.of(7L));
		assertThat(count(jdbc, "select count(*) from audit_log where actor_id = ?", ADMIN)).isEqualTo(4);
	}
}
