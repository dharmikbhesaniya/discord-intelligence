package app.attention.web;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.events.IncomingMessage;
import app.attention.events.IngestService;
import app.attention.guild.GuildService;
import app.attention.profile.CustomRule;
import app.attention.profile.ProfileService;
import app.attention.profile.ProfileService.ChannelChoice;
import app.attention.profile.TopicCatalog;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local preview directory and idempotent sample data seeder activated only with {@code --spring.profiles.active=demo}.
 * Provides an Owner persona (1001), an opted-in Member persona (1002), and a not-yet-enrolled Member (1003).
 */
@Component
@Primary
@Profile("demo")
class DemoWebEnvironment implements DiscordDirectory, ApplicationRunner {

	static final long ACME_GUILD = 900_001L;
	static final long DESIGN_GUILD = 900_002L;

	static final long OWNER_ID = 1001L;
	static final long MEMBER_ID = 1002L;
	static final long NEW_USER_ID = 1003L;

	static final long CH_GENERAL = 910_001L;
	static final long CH_INCIDENTS = 910_002L;
	static final long CH_DEPLOYMENTS = 910_003L;
	static final long CH_EXEC_PRIVATE = 910_004L;
	static final long CH_RESTRICTED = 910_005L;

	static final long CH_DESIGN = 911_001L;
	static final long CH_ROADMAP = 911_002L;
	static final long CH_ANNOUNCE = 911_003L;

	static final long ROLE_BACKEND = 920_001L;
	static final long ROLE_QA = 920_002L;
	static final long ROLE_LEADERSHIP = 920_003L;

	private final GuildService guilds;
	private final EnrollmentService enrollments;
	private final ProfileService profiles;
	private final TopicCatalog topics;
	private final IngestService ingest;

	DemoWebEnvironment(GuildService guilds, EnrollmentService enrollments, ProfileService profiles,
			TopicCatalog topics, IngestService ingest) {
		this.guilds = guilds;
		this.enrollments = enrollments;
		this.profiles = profiles;
		this.topics = topics;
		this.ingest = ingest;
	}

	@Override
	public BotRuntimeInfo runtimeInfo() {
		return new BotRuntimeInfo("", true, 18, 2, 1420, false, true);
	}

	@Override
	public Optional<GuildSnapshot> guild(long guildId) {
		if (guildId == ACME_GUILD) {
			return Optional.of(new GuildSnapshot(
					ACME_GUILD,
					"Acme Engineering",
					null,
					List.of(
							new ChannelInfo(CH_GENERAL, "general", "TEXT", false, true),
							new ChannelInfo(CH_INCIDENTS, "incidents", "TEXT", true, true),
							new ChannelInfo(CH_DEPLOYMENTS, "deployments", "NEWS", false, true),
							new ChannelInfo(CH_EXEC_PRIVATE, "exec-private", "TEXT", true, true),
							new ChannelInfo(CH_RESTRICTED, "restricted-audit", "TEXT", true, false)),
					List.of(
							new RoleInfo(ROLE_LEADERSHIP, "Leadership", false, 0xf59e0b),
							new RoleInfo(ROLE_BACKEND, "Backend", false, 0x3b82f6),
							new RoleInfo(ROLE_QA, "QA", false, 0x10b981),
							new RoleInfo(ACME_GUILD, "@everyone", true, 0))));
		}
		if (guildId == DESIGN_GUILD) {
			return Optional.of(new GuildSnapshot(
					DESIGN_GUILD,
					"Design & Product Guild",
					null,
					List.of(
							new ChannelInfo(CH_ANNOUNCE, "announcements", "NEWS", false, true),
							new ChannelInfo(CH_DESIGN, "design-critique", "TEXT", false, true),
							new ChannelInfo(CH_ROADMAP, "product-roadmap", "TEXT", true, true)),
					List.of(
							new RoleInfo(DESIGN_GUILD, "@everyone", true, 0))));
		}
		return Optional.empty();
	}

	@Override
	public Optional<MemberSnapshot> member(long guildId, long userId) {
		if (guildId == ACME_GUILD) {
			if (userId == OWNER_ID) {
				return Optional.of(new MemberSnapshot(
						OWNER_ID, "Alex Rivera (Owner)", null, false, true,
						Set.of(CH_GENERAL, CH_INCIDENTS, CH_DEPLOYMENTS, CH_EXEC_PRIVATE, CH_RESTRICTED),
						Set.of(ROLE_BACKEND, ROLE_LEADERSHIP)));
			}
			if (userId == MEMBER_ID) {
				return Optional.of(new MemberSnapshot(
						MEMBER_ID, "Sam Patel (Member)", null, false, false,
						Set.of(CH_GENERAL, CH_INCIDENTS, CH_DEPLOYMENTS, CH_RESTRICTED),
						Set.of(ROLE_BACKEND)));
			}
			if (userId == NEW_USER_ID) {
				return Optional.of(new MemberSnapshot(
						NEW_USER_ID, "Jordan Lee (New Member)", null, false, false,
						Set.of(CH_GENERAL, CH_DEPLOYMENTS),
						Set.of()));
			}
		}
		if (guildId == DESIGN_GUILD) {
			if (userId == OWNER_ID) {
				return Optional.of(new MemberSnapshot(
						OWNER_ID, "Alex Rivera (Owner)", null, false, true,
						Set.of(CH_ANNOUNCE, CH_DESIGN, CH_ROADMAP),
						Set.of()));
			}
			if (userId == MEMBER_ID) {
				return Optional.of(new MemberSnapshot(
						MEMBER_ID, "Sam Patel (Member)", null, false, false,
						Set.of(CH_ANNOUNCE, CH_DESIGN),
						Set.of()));
			}
		}
		return Optional.empty();
	}

	@Override
	public void run(ApplicationArguments args) {
		if (guilds.activePolicy(ACME_GUILD).isPresent()) {
			return;
		}
		guilds.installed(ACME_GUILD, "Acme Engineering");
		guilds.installed(DESIGN_GUILD, "Design & Product Guild");

		guilds.updatePolicy(
				ACME_GUILD, OWNER_ID, 1,
				true, true, false, false, true, 30, 24,
				Set.of(CH_GENERAL, CH_INCIDENTS, CH_DEPLOYMENTS), Set.of());

		topics.put(ACME_GUILD, OWNER_ID, "qa", "staging, test env, regression");
		topics.put(ACME_GUILD, OWNER_ID, "checkout", "payments, stripe, cart");
		guilds.addShare(ACME_GUILD, OWNER_ID, CH_INCIDENTS, ROLE_QA);

		// Owner personal enrollment
		enrollments.optIn(ACME_GUILD, OWNER_ID, false,
				Set.of("security", "backend", "deploy"),
				Set.of("INCIDENT", "SECURITY_ALERT", "DECISION"),
				Enrollment.DeliveryMode.IMMEDIATE);

		// Member personal enrollment + rich rules + schedule
		enrollments.optIn(ACME_GUILD, MEMBER_ID, false,
				Set.of("backend", "redis", "deploy", "qa"),
				Set.of("INCIDENT", "SECURITY_ALERT", "RELEASE", "DIRECT_REQUEST"),
				Enrollment.DeliveryMode.IMMEDIATE);
		profiles.setTopics(ACME_GUILD, MEMBER_ID, Set.of("backend", "redis", "deploy", "qa"), Set.of("hiring"));
		profiles.setKeywords(ACME_GUILD, MEMBER_ID, List.of("postgres", "migration"), List.of("sev1", "prod down"));
		profiles.setChannels(ACME_GUILD, MEMBER_ID,
				List.of(new ChannelChoice(CH_INCIDENTS, "#incidents", true)),
				List.of());
		profiles.addRule(ACME_GUILD, MEMBER_ID,
				new CustomRule(null, "QA deploy failures", List.of("deploy failed", "build failed"), false,
						Set.of("qa"), Set.of("RELEASE"), Set.of(CH_DEPLOYMENTS), CustomRule.Action.NOTIFY),
				List.of(new ChannelChoice(CH_DEPLOYMENTS, "#deployments", true)));
		enrollments.setSchedule(ACME_GUILD, MEMBER_ID, "09:00", "23:00-08:00", "Asia/Kolkata", "8");

		// Seed sample messages through the real pipeline so the Inbox has real explainable items
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		ingest.onCreate(new IncomingMessage(
				ACME_GUILD, CH_INCIDENTS, null, 700_001L, OWNER_ID, false, null, false,
				now.minusMinutes(25), null,
				"Production Redis cluster is down and checkout API is returning 500 errors across EU.",
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true, true);
		ingest.onCreate(new IncomingMessage(
				ACME_GUILD, CH_DEPLOYMENTS, null, 700_002L, OWNER_ID, false, null, false,
				now.minusMinutes(12), null,
				"Staging deploy failed during postgres migration step in qa environment.",
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true, false);
		ingest.onCreate(new IncomingMessage(
				ACME_GUILD, CH_GENERAL, null, 700_003L, OWNER_ID, false, null, false,
				now.minusMinutes(5), null,
				"Reminder: security patch window for backend services starts tomorrow at 10:00 UTC.",
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE), true, false);
	}
}
