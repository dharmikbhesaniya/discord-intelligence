package app.attention.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import app.attention.discordadapter.UserError;
import app.attention.web.WebSessionService.OAuthGuild;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Handles Discord OAuth2 authorization URLs, token exchange, and user/guild profile retrieval. */
@Service
class DiscordOAuthService {

	private static final String DISCORD_AUTH_URL = "https://discord.com/oauth2/authorize";
	private static final String DISCORD_API_URL = "https://discord.com/api/v10";
	private static final long BOT_PERMISSIONS = 66560L; // View Channels + Read Message History
	private static final long MANAGE_GUILD_BIT = 0x20L;
	private static final long ADMIN_BIT = 0x8L;

	record OAuthIdentity(long userId, String username, String avatarUrl, List<OAuthGuild> guilds) {
	}

	private final WebProperties properties;
	private final DiscordDirectory directory;
	private final RestClient rest;

	DiscordOAuthService(WebProperties properties, DiscordDirectory directory) {
		this.properties = properties;
		this.directory = directory;
		this.rest = RestClient.builder().baseUrl(DISCORD_API_URL).build();
	}

	String resolvedClientId() {
		if (properties.discordClientId() != null && !properties.discordClientId().isBlank()) {
			return properties.discordClientId().strip();
		}
		return directory.runtimeInfo().clientId();
	}

	boolean isOauthConfigured() {
		return properties.isOauthConfigured(resolvedClientId());
	}

	String botInviteUrl(Long guildId) {
		String clientId = resolvedClientId();
		if (clientId == null || clientId.isBlank()) {
			return "";
		}
		StringBuilder url = new StringBuilder(DISCORD_AUTH_URL)
				.append("?client_id=").append(enc(clientId))
				.append("&scope=").append(enc("bot applications.commands"))
				.append("&permissions=").append(BOT_PERMISSIONS);
		if (guildId != null && guildId > 0) {
			url.append("&guild_id=").append(guildId);
		}
		return url.toString();
	}

	String loginAuthorizeUrl(String state) {
		String clientId = resolvedClientId();
		if (!properties.isOauthConfigured(clientId)) {
			throw new UserError("Discord OAuth2 is not configured on this server.");
		}
		return DISCORD_AUTH_URL
				+ "?client_id=" + enc(clientId)
				+ "&response_type=code"
				+ "&redirect_uri=" + enc(properties.redirectUri())
				+ "&scope=" + enc("identify guilds")
				+ "&state=" + enc(state)
				+ "&prompt=consent";
	}

	OAuthIdentity exchangeCode(String code) {
		String clientId = resolvedClientId();
		if (!properties.isOauthConfigured(clientId)) {
			throw new UserError("Discord OAuth2 is not configured on this server.");
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("client_id", clientId);
		form.add("client_secret", properties.discordClientSecret());
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		form.add("redirect_uri", properties.redirectUri());

		JsonNode tokenRes = rest.post()
				.uri("/oauth2/token")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(JsonNode.class);
		if (tokenRes == null || !tokenRes.hasNonNull("access_token")) {
			throw new UserError("Discord sign-in failed while exchanging the authorization code.");
		}
		String accessToken = tokenRes.get("access_token").asString();

		JsonNode userNode = rest.get()
				.uri("/users/@me")
				.header("Authorization", "Bearer " + accessToken)
				.retrieve()
				.body(JsonNode.class);
		if (userNode == null || !userNode.hasNonNull("id")) {
			throw new UserError("Could not read your Discord account details.");
		}
		long userId = Long.parseLong(userNode.get("id").asString());
		String globalName = userNode.hasNonNull("global_name") ? userNode.get("global_name").asString() : null;
		String username = globalName != null && !globalName.isBlank()
				? globalName
				: userNode.path("username").asString("Discord User");
		String avatarHash = userNode.hasNonNull("avatar") ? userNode.get("avatar").asString() : null;
		String avatarUrl = avatarHash == null || avatarHash.isBlank()
				? null
				: "https://cdn.discordapp.com/avatars/" + userId + "/" + avatarHash + ".png?size=128";

		JsonNode guildsNode = rest.get()
				.uri("/users/@me/guilds")
				.header("Authorization", "Bearer " + accessToken)
				.retrieve()
				.body(JsonNode.class);
		List<OAuthGuild> guilds = new ArrayList<>();
		if (guildsNode != null && guildsNode.isArray()) {
			for (JsonNode g : guildsNode) {
				long gid = Long.parseLong(g.get("id").asString());
				String name = g.path("name").asString("Server");
				String iconHash = g.hasNonNull("icon") ? g.get("icon").asString() : null;
				String iconUrl = iconHash == null || iconHash.isBlank()
						? null
						: "https://cdn.discordapp.com/icons/" + gid + "/" + iconHash + ".png?size=128";
				boolean owner = g.path("owner").asBoolean(false);
				long perms = parseLongOrZero(g.path("permissions").asString("0"));
				boolean canManage = owner || (perms & ADMIN_BIT) != 0 || (perms & MANAGE_GUILD_BIT) != 0;
				guilds.add(new OAuthGuild(gid, name, iconUrl, canManage));
			}
		}
		return new OAuthIdentity(userId, username, avatarUrl, guilds);
	}

	private static long parseLongOrZero(String raw) {
		try {
			return Long.parseLong(raw);
		}
		catch (NumberFormatException e) {
			return 0L;
		}
	}

	private static String enc(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}
}
