package app.attention.enrollment;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.discordadapter.UserError;
import app.attention.guild.GuildService;
import app.attention.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class EnrollmentServiceTests {

	static final long GUILD = 900000000000000001L;
	static final long BACKEND = 900000000000000301L;
	static final long DEVOPS = 900000000000000302L;

	@Autowired
	EnrollmentService enrollments;

	@Autowired
	GuildService guilds;

	@Autowired
	ProfileService profiles;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void setUp() {
		TestData.clean(jdbc);
		guilds.installed(GUILD, "Acme Engineering (test)");
	}

	private void enableGuild() {
		guilds.setIntelligenceEnabled(GUILD, 1, guilds.policy(GUILD).version(), true);
	}

	private Enrollment optInBackend() {
		return enrollments.optIn(GUILD, BACKEND, false, Set.of("backend", "redis"), Set.of("INCIDENT"),
				Enrollment.DeliveryMode.IMMEDIATE);
	}

	@Test
	void cannotOptInBeforeAdminEnablesTheBot_V_ENR_01() {
		assertThatThrownBy(this::optInBackend).isInstanceOf(UserError.class).hasMessageContaining("admin");
		assertThat(enrollments.find(GUILD, BACKEND)).isEmpty();
	}

	@Test
	void botsCannotOptIn_V_ENR_02() {
		enableGuild();
		assertThatThrownBy(() -> enrollments.optIn(GUILD, BACKEND, true, Set.of("backend"), Set.of(), Enrollment.DeliveryMode.IMMEDIATE))
				.isInstanceOf(UserError.class);
	}

	@Test
	void atLeastOneTopicIsRequired() {
		enableGuild();
		assertThatThrownBy(() -> enrollments.optIn(GUILD, BACKEND, false, Set.of(), Set.of(), Enrollment.DeliveryMode.IMMEDIATE))
				.isInstanceOf(UserError.class);
	}

	@Test
	void optInRecordsConsentAndInitialProfile_V_ENR_03() {
		enableGuild();
		Enrollment e = optInBackend();
		assertThat(e.status()).isEqualTo(Enrollment.Status.OPTED_IN);
		assertThat(e.consentVersion()).isEqualTo(EnrollmentService.CONSENT_VERSION);
		assertThat(profiles.profile(GUILD, BACKEND).topics()).containsExactlyInAnyOrder("backend", "redis");
		assertThat(profiles.profile(GUILD, BACKEND).eventTypes()).containsExactly("INCIDENT");
		assertThat(enrollments.countOptedIn(GUILD)).isEqualTo(1);
	}

	@Test
	void rerunningSetupUpdatesChoicesWithoutDuplicates() {
		enableGuild();
		optInBackend();
		enrollments.optIn(GUILD, BACKEND, false, Set.of("postgres"), Set.of(), Enrollment.DeliveryMode.QUIET);
		assertThat(profiles.profile(GUILD, BACKEND).topics()).containsExactly("postgres");
		assertThat(enrollments.find(GUILD, BACKEND).orElseThrow().deliveryMode()).isEqualTo(Enrollment.DeliveryMode.QUIET);
		assertThat(enrollments.countOptedIn(GUILD)).isEqualTo(1);
	}

	@Test
	void outdatedConsentMustBeRenewed_V_ENR_03() {
		enableGuild();
		optInBackend();
		jdbc.sql("update member_enrollment set consent_version = 0").update();
		assertThatThrownBy(() -> enrollments.requireEnrolled(GUILD, BACKEND)).isInstanceOf(UserError.class)
				.hasMessageContaining("privacy notice");
	}

	@Test
	void pausedMembersAreNotCountedAndCanResume() {
		enableGuild();
		optInBackend();
		enrollments.pause(GUILD, BACKEND);
		assertThat(enrollments.countOptedIn(GUILD)).isZero();
		assertThat(enrollments.find(GUILD, BACKEND).orElseThrow().status()).isEqualTo(Enrollment.Status.PAUSED);
		enrollments.resume(GUILD, BACKEND);
		assertThat(enrollments.countOptedIn(GUILD)).isEqualTo(1);
	}

	/** P70: one refused DM (Discord 50007) must not silence a member for good; resuming or opting in again clears it. */
	@Test
	void refusedDmsComeBackAfterResumeOrSetup_P70() {
		enableGuild();
		optInBackend();
		enrollments.markDmUnavailable(GUILD, BACKEND);
		assertThat(enrollments.find(GUILD, BACKEND).orElseThrow().dmAvailable()).isFalse();

		enrollments.resume(GUILD, BACKEND);
		assertThat(enrollments.find(GUILD, BACKEND).orElseThrow().dmAvailable()).as("resume clears it").isTrue();

		enrollments.markDmUnavailable(GUILD, BACKEND);
		optInBackend();
		assertThat(enrollments.find(GUILD, BACKEND).orElseThrow().dmAvailable()).as("/attention setup again clears it").isTrue();
	}

	@Test
	void memberWhoLeftIsNotEnrolled() {
		enableGuild();
		optInBackend();
		enrollments.memberLeft(GUILD, BACKEND);
		assertThat(enrollments.countOptedIn(GUILD)).isZero();
		assertThatThrownBy(() -> enrollments.requireEnrolled(GUILD, BACKEND)).isInstanceOf(UserError.class);
	}

	@Test
	void forgetDeletesEverythingAboutTheMemberAndNothingElse_V_PRIV_03() {
		enableGuild();
		optInBackend();
		enrollments.optIn(GUILD, DEVOPS, false, Set.of("kubernetes"), Set.of("INCIDENT"), Enrollment.DeliveryMode.IMMEDIATE);
		profiles.setKeywords(GUILD, BACKEND, java.util.List.of("checkout"), java.util.List.of("sev1"));

		int deleted = enrollments.forget(GUILD, BACKEND);

		assertThat(deleted).isPositive();
		assertThat(count(jdbc, "select count(*) from member_enrollment where user_id = ?", BACKEND)).isZero();
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ?", BACKEND)).isZero();
		assertThat(count(jdbc, "select count(*) from member_enrollment where user_id = ?", DEVOPS)).isEqualTo(1);
		assertThat(count(jdbc, "select count(*) from attention_rule where user_id = ?", DEVOPS)).isPositive();
		String details = jdbc.sql("select details::text from audit_log where action = 'MEMBER_FORGOTTEN'").query(String.class).single();
		assertThat(details).as("audit keeps counts only").doesNotContain("checkout", "sev1", "backend");
	}

	@Test
	void scheduleIsSaved() {
		enableGuild();
		optInBackend();
		enrollments.setSchedule(GUILD, BACKEND, Schedule.parse("09:30", "23:00-08:00", "Asia/Kolkata", "4"));
		Enrollment e = enrollments.find(GUILD, BACKEND).orElseThrow();
		assertThat(e.digestTime()).hasToString("09:30");
		assertThat(e.quietStart()).hasToString("23:00");
		assertThat(e.quietEnd()).hasToString("08:00");
		assertThat(e.timezone()).isEqualTo("Asia/Kolkata");
		assertThat(e.hourlyCap()).isEqualTo(4);
	}

	@Test
	void settingsRequireOptIn() {
		enableGuild();
		assertThatThrownBy(() -> enrollments.setDeliveryMode(GUILD, BACKEND, Enrollment.DeliveryMode.QUIET))
				.isInstanceOf(UserError.class).hasMessageContaining("/attention setup");
	}
}
