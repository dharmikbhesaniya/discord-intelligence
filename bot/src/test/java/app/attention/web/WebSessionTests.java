package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

import jakarta.servlet.http.Cookie;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** Web dashboard: sign-in, sessions, CSRF, the server list and the static UI. */
class WebSessionTests extends WebTestSupport {

	/** DEV-05 (R12): signing out ends the session on the server, so a copy of the cookie stops working too. */
	@Test
	void signingOutRevokesACopiedSessionCookie_DEV05() throws Exception {
		Cookie copy = oauthSession(MEMBER_ID, List.of());
		mvc.perform(get("/api/servers").cookie(copy)).andExpect(status().isOk());
		mvc.perform(post("/api/auth/logout").cookie(copy).header("X-Requested-With", "AttentionWeb")).andExpect(status().is2xxSuccessful());
		mvc.perform(get("/api/servers").cookie(copy)).andExpect(status().isUnauthorized());
	}

	/** DEV-05: an expired session is refused by the server, whatever the browser still holds. */
	@Test
	void anExpiredSessionIsRefused_DEV05() throws Exception {
		Cookie cookie = oauthSession(MEMBER_ID, List.of());
		mvc.perform(get("/api/servers").cookie(cookie)).andExpect(status().isOk());
		jdbc.sql("update web_session set expires_at = now() - interval '1 minute'").update();
		mvc.perform(get("/api/servers").cookie(cookie)).andExpect(status().isUnauthorized());
	}

	/** DEV-05: expired sessions are removed from the server by the hourly clean-up; live ones stay. */
	@Test
	void expiredSessionsAreCleanedUp_DEV05() {
		oauthSession(MEMBER_ID, List.of());
		oauthSession(OWNER_ID, List.of());
		jdbc.sql("update web_session set expires_at = now() - interval '1 minute' where user_id = ?").param(MEMBER_ID).update();
		sessions.purgeExpired();
		assertThat(jdbc.sql("select user_id from web_session").query(Long.class).list()).containsExactly(OWNER_ID);
	}

	/** DEV-05: the cookie is an opaque random token: no user id, name or expiry a reader could learn or edit. */
	@Test
	void theSessionCookieCarriesNoIdentity_DEV05() {
		String value = oauthSession(MEMBER_ID, List.of()).getValue();
		assertThat(value).doesNotContain(String.valueOf(MEMBER_ID)).doesNotContain("|");
	}

	/** DEV-05 (R-SEC-21): admin rights are re-checked on every request, not taken from the sign-in. */
	@Test
	void anAdminWhoLosesManageServerMidSessionIsRefused_DEV05() throws Exception {
		Cookie owner = oauthSession(OWNER_ID, List.of());
		mvc.perform(get("/api/servers/{g}/admin", GUILD_ID).cookie(owner)).andExpect(status().isOk());
		ownerCanManage = false;
		mvc.perform(put("/api/servers/{g}/admin/policy", GUILD_ID).cookie(owner).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"version":1,"intelligenceEnabled":false,"allowDm":true,"allowModel":false,"confirmModelNotice":false,"allChannels":false,"excludePrivate":true,"retentionDays":30,"contentTtlHours":24,"includedChannelIds":[],"excludedChannelIds":[]}"""))
				.andExpect(status().isForbidden());
		assertThat(guilds.policy(GUILD_ID).version()).as("nothing written").isEqualTo(1);
	}

	/** DEV-05 (R-SEC-22): a member can't read or act on another member's notification by guessing its id. */
	@Test
	void anotherMembersNotificationIsNotFound_DEV05() throws Exception {
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		Cookie member = oauthSession(MEMBER_ID, List.of());
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(member).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		java.util.UUID event = jdbc.sql("""
				insert into source_event (guild_id, channel_id, message_id, revision, op, origin, author_id, created_at)
				values (?, ?, 7001, 1, 'CREATE', 'LIVE', ?, now()) returning event_id""").params(GUILD_ID, CH_GENERAL, MEMBER_ID)
				.query(java.util.UUID.class).single();
		java.util.UUID ownersDecision = jdbc.sql("""
				insert into decision (event_id, guild_id, user_id, outcome, score, components, reason_codes, policy_version, model_version)
				values (?, ?, ?, 'INBOX', 0.5, '{}', '{SCORE_INBOX}', 2, 'rules') returning decision_id""")
				.params(event, GUILD_ID, OWNER_ID).query(java.util.UUID.class).single();
		mvc.perform(post("/api/servers/{g}/member/inbox/{d}/feedback", GUILD_ID, ownersDecision).cookie(member)
						.header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"useful":true}"""))
				.andExpect(status().isNotFound());
		assertThat(jdbc.sql("select count(*) from feedback").query(Long.class).single()).isZero();
	}

	/** DEV-05 (R-SEC-22): a forged OAuth state never signs anyone in. */
	@Test
	void aForgedOAuthStateCreatesNoSession_DEV05() throws Exception {
		MvcResult res = mvc.perform(get("/oauth2/callback").param("code", "abc").param("state", "forged"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", "/?authError=invalid_state"))
				.andReturn();
		assertThat(res.getResponse().getCookie(WebSessionService.SESSION_COOKIE)).isNull();
	}

	@Test
	void serverListOnlyLooksUpServersTheSignedInPersonIsIn() throws Exception {
		var elsewhere = List.of(new WebSessionService.OAuthGuild(777_777L, "Some other server", null, false));
		mvc.perform(get("/api/servers").cookie(oauthSession(MEMBER_ID, elsewhere)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.servers.length()").value(0));

		var here = List.of(new WebSessionService.OAuthGuild(GUILD_ID, "Test Engineering Server", null, false));
		mvc.perform(get("/api/servers").cookie(oauthSession(MEMBER_ID, here)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.servers.length()").value(1))
				.andExpect(jsonPath("$.servers[0].guildId").value(String.valueOf(GUILD_ID)));
	}

	@Test
	void servesStaticUiAndForwardsSpaRoutes() throws Exception {
		mvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(forwardedUrl("index.html"));

		mvc.perform(get("/index.html"))
				.andExpect(status().isOk())
				.andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("Attention Bot"));

		mvc.perform(get("/servers/" + GUILD_ID + "/member"))
				.andExpect(status().isOk())
				.andExpect(forwardedUrl("/index.html"));

		mvc.perform(get("/servers/" + GUILD_ID + "/admin"))
				.andExpect(status().isOk())
				.andExpect(forwardedUrl("/index.html"));
	}

	@Test
	void authRequiresCsrfAndOAuthLoginIssuesState() throws Exception {
		mvc.perform(get("/api/auth/me"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.authenticated").value(false))
				.andExpect(jsonPath("$.oauthConfigured").value(true))
				.andExpect(jsonPath("$.devLoginEnabled").value(true))
				.andExpect(jsonPath("$.botInviteUrl").value(Matchers.containsString("client_id=999000111")));

		mvc.perform(get("/api/servers"))
				.andExpect(status().isUnauthorized());

		mvc.perform(post("/api/auth/dev-login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"userId":"%d","username":"Tester"}""".formatted(MEMBER_ID)))
				.andExpect(status().isForbidden());

		mvc.perform(get("/oauth2/login"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", Matchers.containsString("https://discord.com/oauth2/authorize")))
				.andExpect(header().string("Set-Cookie", Matchers.containsString(WebSessionService.OAUTH_STATE_COOKIE)));
	}
}
