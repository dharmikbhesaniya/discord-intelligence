package app.attention.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import app.attention.profile.TopicCatalog;
import app.attention.web.AdminDtos.*;
import app.attention.web.CommonDtos.*;
import app.attention.web.DiscordDirectory.ChannelInfo;
import app.attention.web.DiscordDirectory.GuildSnapshot;
import app.attention.web.DiscordDirectory.RoleInfo;
import app.attention.web.WebSessionService.WebSession;
import org.springframework.stereotype.Service;

/** Handles server-owner / Manage Server dashboard operations with live permission and optimistic-lock checks. */
@Service
class AdminDashboardService {

	/** The AI notice, naming only the models this bot is set up with, so admins know whose terms to check (P69). */
	static String notice(boolean jev, String writerName) {
		StringBuilder b = new StringBuilder("The bot always runs on its own rules. AI is asked only where the rules are unsure, with daily limits on every call.");
		if (jev) {
			b.append(" TypeSafe Jev makes the judgment calls: what kind of message it is and how urgent when the rules aren't sure, whether it's "
					+ "about a topic or kind members follow even without its exact words, and close calls right at the line between a DM now and "
					+ "the daily digest.");
		}
		if (writerName != null) {
			b.append(" ").append(writerName).append(" only writes: rule drafts from a member's own description and one-line summaries of long "
					+ "messages in DMs and the digest.");
		}
		b.append("\nSent: message text with mentions, emails and secret-like values removed (max 1,000 characters)");
		if (jev) {
			b.append("; names and example words of followed topics and kinds and, for close calls, why a member would hear about it, never who");
		}
		if (writerName != null) {
			b.append("; a member's description when they ask for a draft");
		}
		b.append(".\nNever sent: author IDs, member names, or recipient lists. Check the providers' terms (data use and retention) before "
				+ "enabling this for private channels.\n");
		b.append(jev ? "AI never decides channel access or visibility. Jev can move a message already close to the DM line by one step, never "
				+ "past quiet hours, limits or delivery modes, and never takes back an outage alert or a direct mention."
				: "AI never decides channel access, visibility or who is notified.");
		b.append(" The bot operates normally with rules only.");
		return b.toString();
	}



	private final WebAccessGuard guard;
	private final GuildService guilds;
	private final OptedInCounter optedInCounter;
	private final TopicCatalog topics;
	private final AuditLog audit;
	private final DiscordDirectory directory;
	private final String modelNotice;

	/** DEV-17: whether each configured AI service really works; null when the AI module isn't there. */
	private app.attention.guild.AiStatusSource aiStatus;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	void aiStatus(app.attention.guild.AiStatusSource aiStatus) {
		this.aiStatus = aiStatus;
	}

	AdminDashboardService(WebAccessGuard guard, GuildService guilds, OptedInCounter optedInCounter,
			TopicCatalog topics, AuditLog audit, DiscordDirectory directory,
			@org.springframework.beans.factory.annotation.Value("${attention.model.decision:auto}") String decision,
			@org.springframework.beans.factory.annotation.Value("${attention.model.writer:auto}") String writer,
			@org.springframework.beans.factory.annotation.Value("${attention.model.jev.api-key:}") String jevKey,
			@org.springframework.beans.factory.annotation.Value("${attention.model.claude.api-key:}") String claudeKey,
			@org.springframework.beans.factory.annotation.Value("${attention.model.openai.api-key:}") String openAiKey) {
		this.modelNotice = notice(app.attention.guild.AiSetup.jevOn(decision, jevKey),
				app.attention.guild.AiSetup.writerName(writer, claudeKey, openAiKey));
		this.guard = guard;
		this.guilds = guilds;
		this.optedInCounter = optedInCounter;
		this.topics = topics;
		this.audit = audit;
		this.directory = directory;
	}

	AdminWorkspaceResponse workspace(WebSession session, long guildId) {
		GuildPolicy policy = guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		return buildWorkspace(guildId, policy);
	}

	AdminWorkspaceResponse updatePolicy(WebSession session, long guildId, UpdateAdminPolicyRequest req) {
		guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		if (req.allowModel()) {
			if (!directory.runtimeInfo().modelAvailable()) {
				throw new UserError("No AI model is configured on this bot host.");
			}
			if (!req.confirmModelNotice()) {
				throw new UserError("Confirm the AI data-transfer notice before enabling the model.");
			}
		}
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		Set<Long> included = WebAccessGuard.parseSnowflakes(req.includedChannelIds(), "Included channel");
		Set<Long> excluded = WebAccessGuard.parseSnowflakes(req.excludedChannelIds(), "Excluded channel");
		if (!req.allChannels() && !included.isEmpty() && snap != null) {
			Map<Long, ChannelInfo> byId = new HashMap<>();
			snap.channels().forEach(c -> byId.put(c.id(), c));
			for (long cid : included) {
				ChannelInfo ch = byId.get(cid);
				if (ch == null) {
					throw new UserError("Channel " + cid + " is not a valid text, announcement, forum, or media channel.");
				}
				if (!ch.botHasAccess()) {
					throw new UserError("The bot cannot view #" + ch.name() + ". Grant View Channel there first.");
				}
			}
		}
		GuildPolicy updated = guilds.updatePolicy(
				guildId, session.userId(), req.version(), req.intelligenceEnabled(), req.allowDm(),
				req.allowModel(), req.allChannels(), req.excludePrivate(), req.retentionDays(),
				req.contentTtlHours(), included, excluded);
		if (req.sources() != null) {                                                       // DEV-27: optional sources
			GuildPolicy.Sources wanted = new GuildPolicy.Sources(req.sources().embeds(), req.sources().attachmentNames(),
					req.sources().forumTags(), req.sources().scheduledEvents(),
					req.sources().ageRestricted() == null ? updated.sources().ageRestricted() : req.sources().ageRestricted());
			if (!wanted.equals(updated.sources())) {
				updated = guilds.setSources(guildId, session.userId(), updated.version(), wanted);
			}
		}
		return buildWorkspace(guildId, updated);
	}

	List<ServerTopicDto> upsertTopic(WebSession session, long guildId, String topicId, UpsertServerTopicRequest req) {
		guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		topics.put(guildId, session.userId(), topicId, req.words() == null ? "" : req.words());
		return serverTopics(guildId);
	}

	List<ServerTopicDto> removeTopic(WebSession session, long guildId, String topicId) {
		guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		if (!topics.remove(guildId, session.userId(), topicId)) {
			throw new WebExceptions.NotFoundException("Server topic not found.");
		}
		return serverTopics(guildId);
	}

	List<ShareDto> addShare(WebSession session, long guildId, AddShareRequest req) {
		guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		long channelId = WebAccessGuard.parseSnowflake(req.channelId(), "Channel");
		long roleId = WebAccessGuard.parseSnowflake(req.roleId(), "Role");
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		if (snap != null) {
			if (snap.channels().stream().noneMatch(c -> c.id() == channelId)) {
				throw new UserError("Pick a text, announcement, forum, or media channel in this server.");
			}
			RoleInfo role = snap.roles().stream().filter(r -> r.id() == roleId).findFirst()
					.orElseThrow(() -> new UserError("Role not found in this server."));
			if (role.isPublicRole()) {
				throw new UserError("Sharing with @everyone is not allowed.");
			}
		}
		else if (roleId == guildId) {
			throw new UserError("Sharing with @everyone is not allowed.");
		}
		guilds.addShare(guildId, session.userId(), channelId, roleId);
		return shares(guildId, snap);
	}

	List<ShareDto> removeShare(WebSession session, long guildId, String rawChannelId, String rawRoleId) {
		guard.requireActivePolicy(guildId);
		guard.requireManager(guildId, session.userId());
		long channelId = WebAccessGuard.parseSnowflake(rawChannelId, "Channel");
		long roleId = WebAccessGuard.parseSnowflake(rawRoleId, "Role");
		guilds.removeShare(guildId, session.userId(), channelId, roleId);
		return shares(guildId, directory.guild(guildId).orElse(null));
	}

	private AdminWorkspaceResponse buildWorkspace(long guildId, GuildPolicy policy) {
		GuildSnapshot snap = directory.guild(guildId).orElse(null);
		String guildName = snap != null ? snap.name() : guilds.name(guildId).orElse("Server " + guildId);
		var runtime = directory.runtimeInfo();
		List<ChannelDto> channels = snap == null ? List.of() : snap.channels().stream()
				.map(c -> new ChannelDto(String.valueOf(c.id()), c.name(), c.type(), c.isPrivate(), c.botHasAccess()))
				.toList();
		List<RoleDto> roles = snap == null ? List.of() : snap.roles().stream()
				.filter(r -> !r.isPublicRole())
				.map(r -> new RoleDto(String.valueOf(r.id()), r.name(), r.colorRgb()))
				.toList();
		List<AuditEntryDto> auditEntries = audit.recent(guildId, 25).stream()
				.map(a -> new AuditEntryDto(a.id(), String.valueOf(a.actorId()), a.action(), a.details(), a.at().toString()))
				.toList();
		return new AdminWorkspaceResponse(
				String.valueOf(guildId), guildName, runtime.limitedMode(), runtime.modelAvailable(), modelNotice,
				optedInCounter.countOptedIn(guildId), runtime.gatewayPingMs(), runtime.guildCount(), runtime.uptimeSeconds(),
				new AdminPolicyDto(policy.version(), policy.intelligenceEnabled(), policy.allowDm(), policy.allowModel(),
						policy.allChannels(), policy.excludePrivate(), policy.contentTtlHours(), policy.retentionDays(),
						policy.includedChannels().stream().map(String::valueOf).sorted().toList(),
						policy.excludedChannels().stream().map(String::valueOf).sorted().toList(),
						new SourcesDto(policy.sources().embeds(), policy.sources().attachmentNames(), policy.sources().forumTags(),
								policy.sources().scheduledEvents(), policy.sources().ageRestricted())),
				channels, roles, topics.defaultIds(), serverTopics(guildId), shares(guildId, snap), auditEntries,
				aiStatus == null || !runtime.modelAvailable() ? null : aiStatus.summary());
	}

	private List<ServerTopicDto> serverTopics(long guildId) {
		List<ServerTopicDto> out = new ArrayList<>();
		topics.serverTopics(guildId).forEach((id, terms) -> out.add(new ServerTopicDto(id, terms)));
		return out;
	}

	private List<ShareDto> shares(long guildId, GuildSnapshot snap) {
		Map<Long, String> channelNames = WebAccessGuard.channelNames(snap);
		Map<Long, String> roleNames = new HashMap<>();
		if (snap != null) {
			snap.roles().forEach(r -> roleNames.put(r.id(), r.name()));
		}
		return guilds.shares(guildId).stream()
				.map(s -> new ShareDto(
						String.valueOf(s.channelId()),
						channelNames.getOrDefault(s.channelId(), String.valueOf(s.channelId())),
						String.valueOf(s.roleId()),
						roleNames.getOrDefault(s.roleId(), String.valueOf(s.roleId()))))
				.toList();
	}
}
