package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.guild.GuildService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Shared setup for the web dashboard tests: a stub Discord directory, a fresh test server, and sign-in helpers. */
@IntegrationTest
@AutoConfigureMockMvc
@Import(WebTestSupport.StubDirectoryConfig.class)
@TestPropertySource(properties = {
		"attention.web.discord-client-id=999000111",
		"attention.web.discord-client-secret=test-secret",
		"attention.web.dev-login-enabled=true"
})
abstract class WebTestSupport {

	static final long GUILD_ID = 100_001L;
	static final long OWNER_ID = 200_001L;
	static final long MEMBER_ID = 200_002L;
	static final long OUTSIDER_ID = 200_999L;

	static final long CH_GENERAL = 300_001L;
	static final long CH_INCIDENTS = 300_002L;
	static final long CH_NO_BOT = 300_003L;
	static final long ROLE_EVERYONE = GUILD_ID;
	static final long ROLE_QA = 400_001L;
	/** DEV-05: the owner's Manage Server permission, switchable mid-session like Discord's live data. */
	static volatile boolean ownerCanManage = true;

	@TestConfiguration
	static class StubDirectoryConfig {
		@Bean
		@Primary
		DiscordDirectory stubDiscordDirectory() {
			return new DiscordDirectory() {
				@Override
				public BotRuntimeInfo runtimeInfo() {
					return new BotRuntimeInfo("999000111", true, 24, 1, 3600, false, false);
				}

				@Override
				public Optional<GuildSnapshot> guild(long guildId) {
					if (guildId != GUILD_ID) {
						return Optional.empty();
					}
					return Optional.of(new GuildSnapshot(
							GUILD_ID,
							"Test Engineering Server",
							null,
							List.of(
									new ChannelInfo(CH_GENERAL, "general", "TEXT", false, true),
									new ChannelInfo(CH_INCIDENTS, "incidents", "TEXT", true, true),
									new ChannelInfo(CH_NO_BOT, "locked-logs", "TEXT", true, false)),
							List.of(
									new RoleInfo(ROLE_QA, "QA", false, 0x3b82f6),
									new RoleInfo(ROLE_EVERYONE, "@everyone", true, 0))));
				}

				@Override
				public Optional<MemberSnapshot> member(long guildId, long userId) {
					if (guildId != GUILD_ID) {
						return Optional.empty();
					}
					if (userId == OWNER_ID) {
						return Optional.of(new MemberSnapshot(
								OWNER_ID, "Server Owner", null, false, ownerCanManage,
								Set.of(CH_GENERAL, CH_INCIDENTS, CH_NO_BOT), Set.of(ROLE_QA)));
					}
					if (userId == MEMBER_ID) {
						return Optional.of(new MemberSnapshot(
								MEMBER_ID, "Regular Member", null, false, false,
								Set.of(CH_GENERAL), Set.of(ROLE_QA)));
					}
					return Optional.empty();
				}
			};
		}
	}

	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired GuildService guilds;

	@BeforeEach
	void setupGuild() {
		TestData.clean(jdbc);
		guilds.installed(GUILD_ID, "Test Engineering Server");
		ownerCanManage = true;
	}

	@Autowired app.attention.profile.ProfileService profiles;
	@Autowired app.attention.profile.ProfileTimingService timing;
	@Autowired app.attention.enrollment.EnrollmentService enrollmentService;

	/** Sends {@code json} as the signed-in person, with the CSRF header the web page sends. */
	org.springframework.test.web.servlet.ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			Cookie session, String json) throws Exception {
		return mvc.perform(request.cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** Saves one member settings section. */
	org.springframework.test.web.servlet.ResultActions saveAs(Cookie session, String path, String json) throws Exception {
		return send(put("/api/servers/{g}/member/" + path, GUILD_ID), session, json);
	}

	@Autowired WebSessionService sessions;

	/** A signed session cookie as Discord sign-in would create it, with the person's server list. */
	jakarta.servlet.http.Cookie oauthSession(long userId, List<WebSessionService.OAuthGuild> theirServers) {
		var response = new org.springframework.mock.web.MockHttpServletResponse();
		sessions.createSession(response, userId, "Signed In", null, false, theirServers);
		String raw = response.getHeader(org.springframework.http.HttpHeaders.SET_COOKIE);
		String value = raw.substring(raw.indexOf('=') + 1, raw.indexOf(';'));
		return new jakarta.servlet.http.Cookie(WebSessionService.SESSION_COOKIE, value);
	}

	Cookie devSignIn(long userId, String username) throws Exception {
		MvcResult res = mvc.perform(post("/api/auth/dev-login")
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"userId":"%d","username":"%s"}""".formatted(userId, username)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.authenticated").value(true))
				.andReturn();
		Cookie cookie = res.getResponse().getCookie(WebSessionService.SESSION_COOKIE);
		assertThat(cookie).isNotNull();
		return cookie;
	}
}
