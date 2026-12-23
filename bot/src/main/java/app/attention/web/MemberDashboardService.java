package app.attention.web;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import app.attention.discordadapter.UserError;
import app.attention.enrollment.Enrollment;
import app.attention.enrollment.EnrollmentService;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import app.attention.profile.Profile;
import app.attention.profile.ProfileService;
import app.attention.profile.TopicCatalog;
import app.attention.web.CommonDtos.*;
import app.attention.web.MemberDtos.*;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.MemberSnapshot;
import app.attention.web.WebSessionService.WebSession;
import org.springframework.stereotype.Service;

import static app.attention.web.MemberViews.*;
/** Member dashboard core: the server list, the workspace page, opt-in, pause, resume, forget and cross-server preferences. */
@Service
class MemberDashboardService {

	static final String CONSENT_NOTICE = """
			Attention Bot only processes messages in channels permitted by this server's admins and visible to you.
			Notifications use only the topics, keywords, channels, message kinds, and rules you configure here.
			Message text is encrypted briefly to evaluate relevance and urgency, then automatically deleted.
			You can pause notifications or delete all your stored data in this server at any time.""";

	private final WebAccessGuard guard;
	private final GuildService guilds;
	private final OptedInCounter optedInCounter;
	private final EnrollmentService enrollments;
	private final ProfileService profiles;
	private final TopicCatalog topics;
	private final DiscordDirectory directory;
	private final DiscordOAuthService oauth;
	private final app.attention.enrollment.MemberPreferences preferences;
	private final MemberSettingsService settings;

	MemberDashboardService(WebAccessGuard guard, GuildService guilds, OptedInCounter optedInCounter, EnrollmentService enrollments,
			ProfileService profiles, TopicCatalog topics, DiscordDirectory directory, DiscordOAuthService oauth,
			app.attention.enrollment.MemberPreferences preferences, MemberSettingsService settings) {
		this.guard = guard;
		this.guilds = guilds;
		this.optedInCounter = optedInCounter;
		this.enrollments = enrollments;
		this.profiles = profiles;
		this.topics = topics;
		this.directory = directory;
		this.oauth = oauth;
		this.preferences = preferences;
		this.settings = settings;
	}

	ServerListResponse listServers(WebSession session) {
		List<ActiveServerSummary> active = new ArrayList<>();
		Set<Long> activeIds = new LinkedHashSet<>();
		// Discord sign-in tells us which servers the person is in; looking them up in every other server the bot is in
		// would cost one Discord API call each. Without that list (dev sign-in, or after a restart) check them all.
		Set<Long> theirServers = new java.util.HashSet<>();
		session.oauthGuilds().forEach(g -> theirServers.add(g.guildId()));
		for (GuildPolicy p : guilds.activePolicies()) {
			long gid = p.guildId();
			activeIds.add(gid);
			if (!theirServers.isEmpty() && !theirServers.contains(gid)) {
				continue;
			}
			var memberOpt = directory.member(gid, session.userId());
			if (memberOpt.isEmpty()) {
				continue;
			}
			MemberSnapshot member = memberOpt.get();
			GuildSnapshot snap = directory.guild(gid).orElse(null);
			String name = snap != null ? snap.name() : guilds.name(gid).orElse("Server " + gid);
			String icon = snap != null ? snap.iconUrl() : null;
			String status = enrollments.find(gid, session.userId()).map(e -> e.status().name()).orElse("NOT_ENROLLED");
			active.add(new ActiveServerSummary(String.valueOf(gid), name, icon, p.intelligenceEnabled(),
					member.canManageServer(), optedInCounter.countOptedIn(gid), status));
		}
		List<InvitableServerSummary> invitable = session.oauthGuilds().stream()
				.filter(g -> g.canManage() && !activeIds.contains(g.guildId()))
				.map(g -> new InvitableServerSummary(String.valueOf(g.guildId()), g.name(), g.iconUrl(),
						oauth.botInviteUrl(g.guildId())))
				.toList();
		return new ServerListResponse(active, invitable, oauth.botInviteUrl(null));
	}

	MemberWorkspaceResponse workspace(WebSession session, long guildId) {
		GuildPolicy policy = guard.requireActivePolicy(guildId);
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		String guildName = snap != null ? snap.name() : guilds.name(guildId).orElse("Server " + guildId);
		String iconUrl = snap != null ? snap.iconUrl() : null;

		Enrollment enrollment = enrollments.find(guildId, session.userId())
				.filter(e -> e.status() != Enrollment.Status.LEFT)
				.orElse(null);
		Profile profile = enrollment == null ? Profile.empty() : profiles.profile(guildId, session.userId());
		List<ChannelDto> visible = snap == null ? List.of() : snap.channels().stream()
				.filter(c -> member.visibleChannelIds().contains(c.id()))
				.map(c -> new ChannelDto(String.valueOf(c.id()), c.name(), c.type(), c.isPrivate(), c.botHasAccess()))
				.toList();

		List<ServerTopicDto> serverTopics = new ArrayList<>();
		topics.serverTopics(guildId).forEach((id, terms) -> serverTopics.add(new ServerTopicDto(id, terms)));

		return new MemberWorkspaceResponse(
				String.valueOf(guildId), guildName, iconUrl, policy.intelligenceEnabled(), policy.allowDm(),
				directory.runtimeInfo().limitedMode(), member.canManageServer(), EnrollmentService.CONSENT_VERSION,
				CONSENT_NOTICE, toEnrollmentDto(enrollment), toProfileDto(profile), visible, topics.defaultIds(),
				serverTopics, eventTypeOptions(), deliveryModeOptions(), feedbackReasonOptions(),
				app.attention.profile.KindPresets.ALL.stream().map(p -> new KindPresetDto(p.key(), p.name(), p.words())).toList(),
				settings.snoozed(guildId, session.userId()), settings.temporaryDtos(guildId, session.userId()),
				app.attention.enrollment.SetupTemplates.ALL.stream().map(t -> new SetupTemplateDto(t.id(), t.name(), t.description(), t.topics(),
						t.eventTypes(), t.mode().name())).toList());
	}

	EnrollmentDto optIn(WebSession session, long guildId, OptInRequest req) {
		guard.requireActivePolicy(guildId);
		MemberSnapshot member = guard.requireMember(guildId, session.userId());
		Set<String> pickedTopics = req.topics() == null ? Set.of() : new LinkedHashSet<>(req.topics());
		Set<String> pickedEvents = req.eventTypes() == null ? Set.of() : new LinkedHashSet<>(req.eventTypes());
		Enrollment saved = enrollments.optIn(guildId, session.userId(), member.isBot(), pickedTopics, pickedEvents,
				parseDeliveryMode(req.deliveryMode()));
		return toEnrollmentDto(saved);
	}

	EnrollmentDto pause(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		enrollments.pause(guildId, session.userId());
		return toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
	}

	EnrollmentDto resume(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		enrollments.resume(guildId, session.userId());
		return toEnrollmentDto(enrollments.find(guildId, session.userId()).orElse(null));
	}

	int forget(WebSession session, long guildId) {
		guard.requireMember(guildId, session.userId());
		return enrollments.forget(guildId, session.userId());
	}

	PreferencesDto savePreferences(WebSession session, PreferencesRequest req) {
		if (req == null || req.combineDigests() == null) {
			throw new UserError("Say whether to combine your digests.");
		}
		preferences.setCombineDigests(session.userId(), req.combineDigests());
		return new PreferencesDto(preferences.combineDigests(session.userId()));
	}
}
