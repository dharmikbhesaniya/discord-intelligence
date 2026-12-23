package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.attention.IntegrationTest;
import app.attention.TestData;
import app.attention.guild.GuildService;
import jakarta.servlet.http.Cookie;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

@IntegrationTest
@AutoConfigureMockMvc
@Import(WebDashboardTests.StubDirectoryConfig.class)
@TestPropertySource(properties = {
		"attention.web.discord-client-id=999000111",
		"attention.web.discord-client-secret=test-secret",
		"attention.web.dev-login-enabled=true"
})
class WebDashboardTests {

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

	org.springframework.test.web.servlet.ResultActions saveAs(Cookie session, String path, String json) throws Exception {
		return mvc.perform(put("/api/servers/{g}/member/" + path, GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/**
	 * DEV-24 (R-UI-09): a page that loaded older settings can't silently overwrite a change made since (in Discord or
	 * another tab). It gets 409 with a plain reason and nothing changes; a page with current data, or a client that sends
	 * no "previous" (older clients, the API), saves as before.
	 */
	@Test
	void aStalePageCantOverwriteNewerSettings_DEV24() throws Exception {
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		String loaded = """
				{"topics":["security"],"mutedTopics":[],"keywords":[],"alwaysKeywords":[],"highChannelIds":[],"ignoredChannelIds":[],
				 "eventTypes":["INCIDENT"],"rules":[],"customKinds":[]}""";

		// Meanwhile, in Discord: the member also watches "backend" and adds a keyword.
		profiles.setTopics(GUILD_ID, MEMBER_ID, Set.of("security", "backend"), Set.of());
		profiles.setKeywords(GUILD_ID, MEMBER_ID, List.of("redis"), List.of());

		saveAs(session, "topics", """
				{"watch":["security","frontend"],"mute":[],"previous":%s}""".formatted(loaded))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value(Matchers.containsString("changed by someone else")));
		saveAs(session, "keywords", """
				{"watch":"","always":"kraken","previous":%s}""".formatted(loaded))
				.andExpect(status().isConflict());
		org.assertj.core.api.Assertions.assertThat(profiles.profile(GUILD_ID, MEMBER_ID).topics()).as("nothing overwritten")
				.containsExactlyInAnyOrder("security", "backend");
		org.assertj.core.api.Assertions.assertThat(profiles.profile(GUILD_ID, MEMBER_ID).keywords()).containsExactly("redis");

		saveAs(session, "topics", """
				{"watch":["security","backend","frontend"],"mute":[],"previous":%s}""".formatted(loaded.replace("[\"security\"],\"mutedTopics\"", "[\"backend\",\"security\"],\"mutedTopics\"")))
				.andExpect(status().isOk());
		saveAs(session, "channels", """
				{"highChannelIds":["%d"],"ignoredChannelIds":[]}""".formatted(CH_GENERAL))
				.andExpect(status().isOk());

		// Notifications: the stale page still thinks the mode is IMMEDIATE.
		enrollmentService.setDeliveryMode(GUILD_ID, MEMBER_ID, app.attention.enrollment.Enrollment.DeliveryMode.DIGEST_ONLY);
		saveAs(session, "notifications", """
				{"deliveryMode":"IMPORTANT_ONLY","digestTime":"17:00","quietHours":"","timezone":"UTC","hourlyCap":"6",
				 "previous":{"status":"OPTED_IN","consentVersion":1,"deliveryMode":"IMMEDIATE","digestTime":"17:00","timezone":"UTC",
				 "quietStart":"","quietEnd":"","hourlyCap":6,"dmAvailable":true}}""")
				.andExpect(status().isConflict());
		org.assertj.core.api.Assertions.assertThat(enrollmentService.find(GUILD_ID, MEMBER_ID).orElseThrow().deliveryMode())
				.isEqualTo(app.attention.enrollment.Enrollment.DeliveryMode.DIGEST_ONLY);
	}

	/** DEV-25: the cross-server inbox and the combined-digest choice: signed-in only, the member's own data, filters checked. */
	@Test
	void theAllServersInboxAndDigestChoiceAreTheMembersOwn_DEV25() throws Exception {
		mvc.perform(get("/inbox")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
		mvc.perform(get("/api/me/inbox")).andExpect(status().isUnauthorized());
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		mvc.perform(get("/api/me/inbox").cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0))
				.andExpect(jsonPath("$.unavailable.length()").value(0))
				.andExpect(jsonPath("$.servers[0].guildId").value(String.valueOf(GUILD_ID)))
				.andExpect(jsonPath("$.combineDigests").value(false));
		mvc.perform(get("/api/me/inbox").param("outcome", "EVERYTHING").cookie(session)).andExpect(status().isBadRequest());
		mvc.perform(put("/api/me/preferences").cookie(session).contentType(MediaType.APPLICATION_JSON).content("""
				{"combineDigests":true}""")).andExpect(status().isForbidden());                     // not from the dashboard page
		mvc.perform(put("/api/me/preferences").cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"combineDigests":true}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.combineDigests").value(true));
		mvc.perform(get("/api/me/inbox").cookie(session)).andExpect(jsonPath("$.combineDigests").value(true));
	}

	/** DEV-26: follow-ups are the member's own: signed-in only, marks need the security header, a valid state and their own item. */
	@Test
	void followUpsAreTheMembersOwn_DEV26() throws Exception {
		mvc.perform(get("/follow-ups")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
		mvc.perform(get("/api/me/follow-ups")).andExpect(status().isUnauthorized());
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		mvc.perform(get("/api/me/follow-ups").cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0))
				.andExpect(jsonPath("$.incidents.length()").value(0));
		String path = "/api/me/follow-ups/" + GUILD_ID + "/123456789";
		mvc.perform(put(path).cookie(session).contentType(MediaType.APPLICATION_JSON).content("""
				{"state":"DONE"}""")).andExpect(status().isForbidden());
		mvc.perform(put(path).cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"state":"FINISHED"}""")).andExpect(status().isBadRequest());
		mvc.perform(put(path).cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"state":"DONE"}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value(Matchers.containsString("isn't one of your follow-ups")));
	}

	/** DEV-28: snooze and resume a rule, follow something temporarily, and reminders: the member's own, checked, CSRF-protected. */
	@Test
	void timingControlsOnTheWeb_DEV28() throws Exception {
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		String rule = profiles.addRule(GUILD_ID, MEMBER_ID, new app.attention.profile.CustomRule(null, "Kraken", List.of("kraken"), false,
				Set.of(), Set.of(), Set.of(), app.attention.profile.CustomRule.Action.DIGEST), List.of()).id().toString();
		String snooze = "/api/servers/" + GUILD_ID + "/member/rules/" + rule + "/snooze";
		mvc.perform(put(snooze).cookie(session).contentType(MediaType.APPLICATION_JSON).content("""
				{"duration":"1d"}""")).andExpect(status().isForbidden());
		mvc.perform(put(snooze).cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"duration":"2y"}""")).andExpect(status().isBadRequest());
		mvc.perform(put(snooze).cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"duration":"1d"}""")).andExpect(status().isOk());
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(session))
				.andExpect(jsonPath("$.snoozedUntil['" + rule + "']").exists())
				.andExpect(jsonPath("$.profile.rules[0].action").value("DIGEST"));
		mvc.perform(put(snooze).cookie(session).header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"duration":"resume"}""")).andExpect(status().isOk());
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(session)).andExpect(jsonPath("$.snoozedUntil['" + rule + "']").doesNotExist());

		mvc.perform(post("/api/servers/{g}/member/temporary", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"type":"KEYWORD","value":"kraken","days":7}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].value").value("kraken"));
		mvc.perform(post("/api/servers/{g}/member/temporary", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"type":"KEYWORD","value":"x","days":90}""")).andExpect(status().isBadRequest());
		String temp = timing.temporary(GUILD_ID, MEMBER_ID).getFirst().id().toString();
		mvc.perform(delete("/api/servers/{g}/member/temporary/{id}", GUILD_ID, temp).cookie(session).header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

		mvc.perform(put("/api/me/reminders/{g}/{m}", GUILD_ID, 123456789L).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"at":"2099-01-01T10:00"}"""))
				.andExpect(status().isBadRequest());                                                         // not their message
	}

	/** DEV-29: search and saved items on the web: signed-in only, checked input, the member's own items, CSRF on saving. */
	@Test
	void searchAndSavedItemsOnTheWeb_DEV29() throws Exception {
		mvc.perform(get("/api/me/inbox").param("q", "redis")).andExpect(status().isUnauthorized());
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		mvc.perform(get("/api/me/inbox").param("q", "r").cookie(session)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/me/inbox").param("q", "redis").param("saved", "true").cookie(session))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
		mvc.perform(put("/api/me/saved/{g}/{m}", GUILD_ID, 123456789L).cookie(session)).andExpect(status().isForbidden());
		mvc.perform(put("/api/me/saved/{g}/{m}", GUILD_ID, 123456789L).cookie(session).header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isBadRequest());                                                         // not opted in / not theirs
	}

	/** DEV-31: the web offers the guided templates; looking at them opts nobody in. */
	@Test
	void setupTemplatesAreOfferedAndOptInStaysExplicit_DEV31() throws Exception {
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.setupTemplates.length()").value(5))
				.andExpect(jsonPath("$.setupTemplates[0].id").value("developer"))
				.andExpect(jsonPath("$.setupTemplates[4].deliveryMode").value("DIGEST_ONLY"))
				.andExpect(jsonPath("$.enrollment").doesNotExist());
	}

	/** The web shows and saves whether the bot also DMs a member when Discord already pinged them. */
	@Test
	void theNativePingChoiceIsShownAndSaved() throws Exception {
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.skipNativePings").value(true));
		saveAs(session, "notifications", """
				{"deliveryMode":"IMMEDIATE","digestTime":"17:00","quietHours":"","timezone":"UTC","hourlyCap":"6","skipNativePings":false,
				 "ageRestrictedOptIn":true}""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.skipNativePings").value(false))
				.andExpect(jsonPath("$.ageRestrictedOptIn").value(true));
		org.assertj.core.api.Assertions.assertThat(enrollmentService.find(GUILD_ID, MEMBER_ID).orElseThrow().skipNativePings()).isFalse();
	}

	/** DEV-14: the web says when a rule conflicts with another, and refuses the same rule twice. */
	@Test
	void ruleConflictsAreShownAndDuplicatesRefused_DEV14() throws Exception {
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		Cookie session = oauthSession(MEMBER_ID, List.of());
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		String never = """
				{"name":"staging","phrases":["staging"],"allPhrases":false,"topics":[],"eventTypes":[],"channelIds":[],"action":"NEVER"}""";
		mvc.perform(post("/api/servers/{g}/member/rules", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON).content(never))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.warnings").isEmpty());
		mvc.perform(post("/api/servers/{g}/member/rules", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON).content(never))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/servers/{g}/member/rules/propose", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"description":"alert me right away when \\"staging\\" is down"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.warnings[0]").value(org.hamcrest.Matchers.containsString("never")));
	}

	/** DEV-11: the dashboard offers the ready-made kinds and adds one in a click. */
	@Test
	void memberAddsAReadyMadeKind_DEV11() throws Exception {
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		Cookie session = oauthSession(MEMBER_ID, List.of());
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kindPresets[?(@.key == 'jobs')].name").value("Job postings"));
		mvc.perform(post("/api/servers/{g}/member/custom-kinds/presets/{k}", GUILD_ID, "jobs").cookie(session).header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customKinds[0].name").value("Job postings"));
		mvc.perform(post("/api/servers/{g}/member/custom-kinds/presets/{k}", GUILD_ID, "jobs").cookie(session).header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isBadRequest());
	}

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

	@Autowired WebSessionService sessions;

	/** A signed session cookie as Discord sign-in would create it, with the person's server list. */
	jakarta.servlet.http.Cookie oauthSession(long userId, List<WebSessionService.OAuthGuild> theirServers) {
		var response = new org.springframework.mock.web.MockHttpServletResponse();
		sessions.createSession(response, userId, "Signed In", null, false, theirServers);
		String raw = response.getHeader(org.springframework.http.HttpHeaders.SET_COOKIE);
		String value = raw.substring(raw.indexOf('=') + 1, raw.indexOf(';'));
		return new jakarta.servlet.http.Cookie(WebSessionService.SESSION_COOKIE, value);
	}

	@Test
	void memberAddsFollowsAndRemovesTheirOwnMessageKind() throws Exception {
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk());

		String added = mvc.perform(post("/api/servers/{g}/member/custom-kinds", GUILD_ID).cookie(session)
						.header("X-Requested-With", "AttentionWeb").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"Customer complaints","words":"refund, chargeback, angry customer"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customKinds[0].name").value("Customer complaints"))
				.andExpect(jsonPath("$.customKinds[0].phrases.length()").value(3))
				.andExpect(jsonPath("$.customKinds[0].following").value(true))
				.andReturn().getResponse().getContentAsString();
		String kindId = added.replaceAll("(?s).*\"customKinds\":\\[\\{\"id\":\"([0-9a-f-]+)\".*", "$1");

		// Save Message Kinds without the kind: built-in kinds saved, own kind unfollowed but kept.
		mvc.perform(put("/api/servers/{g}/member/events", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"eventTypes":["INCIDENT","DEADLINE"],"customKindIds":[]}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.eventTypes.length()").value(2))
				.andExpect(jsonPath("$.customKinds[0].following").value(false));

		mvc.perform(post("/api/servers/{g}/member/custom-kinds", GUILD_ID).cookie(session).header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"Deadlines","words":"due"}"""))
				.andExpect(status().isBadRequest());

		mvc.perform(delete("/api/servers/{g}/member/custom-kinds/{k}", GUILD_ID, kindId).cookie(session)
						.header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customKinds.length()").value(0));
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

	@Test
	void memberCanOptInConfigureProfileRulesAndForgetData() throws Exception {
		Cookie session = devSignIn(MEMBER_ID, "Regular Member");

		// Member lists servers and sees only servers they belong to, with canManageServer=false
		mvc.perform(get("/api/servers").cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.servers[0].guildId").value(String.valueOf(GUILD_ID)))
				.andExpect(jsonPath("$.servers[0].canManageServer").value(false))
				.andExpect(jsonPath("$.servers[0].enrollmentStatus").value("NOT_ENROLLED"));

		// Visible channels exclude #incidents because MEMBER_ID cannot see it
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visibleChannels.length()").value(1))
				.andExpect(jsonPath("$.visibleChannels[0].id").value(String.valueOf(CH_GENERAL)));

		// Opt-in fails until server owner turns intelligence on
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isBadRequest());

		// Owner enables intelligence
		guilds.setIntelligenceEnabled(GUILD_ID, OWNER_ID, 1, true);

		// Member opts in
		mvc.perform(post("/api/servers/{g}/member/opt-in", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"topics":["security"],"eventTypes":["INCIDENT"],"deliveryMode":"IMMEDIATE"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OPTED_IN"));

		// Mute wins over watch in topics
		mvc.perform(put("/api/servers/{g}/member/topics", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"watch":["security","backend"],"mute":["security"]}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.warning").value(Matchers.containsString("security")))
				.andExpect(jsonPath("$.watchedTopics[0]").value("backend"))
				.andExpect(jsonPath("$.mutedTopics[0]").value("security"));

		// Hidden channel cannot be saved by member (V-RULE-04)
		mvc.perform(put("/api/servers/{g}/member/channels", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"highChannelIds":["%d"],"ignoredChannelIds":[]}""".formatted(CH_INCIDENTS)))
				.andExpect(status().isBadRequest());

		// Propose and save custom rule
		mvc.perform(post("/api/servers/{g}/member/rules/propose", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"description":"alert me when someone says \\"redis down\\" in #general"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.phrases[0]").value("redis down"));

		MvcResult ruleRes = mvc.perform(post("/api/servers/{g}/member/rules", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"Redis Alerts","phrases":["redis down"],"allPhrases":false,"topics":[],"eventTypes":[],"channelIds":["%d"],"action":"NOTIFY"}"""
								.formatted(CH_GENERAL)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andReturn();

		String ruleId = tools.jackson.databind.json.JsonMapper.builder().build()
				.readTree(ruleRes.getResponse().getContentAsString()).get("id").asString();

		// Schedule update & pause/resume
		mvc.perform(put("/api/servers/{g}/member/notifications", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"deliveryMode":"DIGEST_ONLY","digestTime":"09:30","quietHours":"23:00-07:00","timezone":"Asia/Kolkata","hourlyCap":"4"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deliveryMode").value("DIGEST_ONLY"))
				.andExpect(jsonPath("$.hourlyCap").value(4));

		mvc.perform(post("/api/servers/{g}/member/pause", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAUSED"));

		mvc.perform(delete("/api/servers/{g}/member/rules/{id}", GUILD_ID, ruleId)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isNoContent());

		// Forget deletes enrollment + rules
		mvc.perform(delete("/api/servers/{g}/member/data", GUILD_ID)
						.cookie(session)
						.header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deleted").value(Matchers.greaterThanOrEqualTo(1)));
	}

	@Test
	void serverOwnerPolicyTopicsSharingAndGuards() throws Exception {
		Cookie memberCookie = devSignIn(MEMBER_ID, "Regular Member");
		Cookie outsiderCookie = devSignIn(OUTSIDER_ID, "Outsider");
		Cookie ownerCookie = devSignIn(OWNER_ID, "Server Owner");

		// Non-manager and outsider are forbidden from admin endpoints
		mvc.perform(get("/api/servers/{g}/admin", GUILD_ID).cookie(memberCookie))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/servers/{g}/member", GUILD_ID).cookie(outsiderCookie))
				.andExpect(status().isForbidden());

		// Owner reads admin workspace
		mvc.perform(get("/api/servers/{g}/admin", GUILD_ID).cookie(ownerCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.policy.version").value(1))
				.andExpect(jsonPath("$.roles.length()").value(1))
				.andExpect(jsonPath("$.roles[0].name").value("QA"));

		// Including channel without bot View Channel fails (V-CFG-02)
		mvc.perform(put("/api/servers/{g}/admin/policy", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"version":1,"intelligenceEnabled":true,"allowDm":true,"allowModel":false,"confirmModelNotice":false,"allChannels":false,"excludePrivate":true,"retentionDays":30,"contentTtlHours":24,"includedChannelIds":["%d"],"excludedChannelIds":[]}"""
								.formatted(CH_NO_BOT)))
				.andExpect(status().isBadRequest());

		// Valid policy save bumps version to 2
		mvc.perform(put("/api/servers/{g}/admin/policy", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"version":1,"intelligenceEnabled":true,"allowDm":true,"allowModel":false,"confirmModelNotice":false,"allChannels":true,"excludePrivate":false,"retentionDays":14,"contentTtlHours":12,"includedChannelIds":[],"excludedChannelIds":["%d"]}"""
								.formatted(CH_NO_BOT)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.policy.version").value(2))
				.andExpect(jsonPath("$.policy.intelligenceEnabled").value(true))
				.andExpect(jsonPath("$.policy.allChannels").value(true))
				.andExpect(jsonPath("$.policy.excludePrivate").value(false));

		// DEV-27: the extra sources start off and are saved with the policy
		mvc.perform(get("/api/servers/{g}/admin", GUILD_ID).cookie(ownerCookie))
				.andExpect(jsonPath("$.policy.sources.embeds").value(false))
				.andExpect(jsonPath("$.policy.sources.scheduledEvents").value(false))
				.andExpect(jsonPath("$.policy.sources.ageRestricted").value(false));
		mvc.perform(put("/api/servers/{g}/admin/policy", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"version":2,"intelligenceEnabled":true,"allowDm":true,"allowModel":false,"confirmModelNotice":false,"allChannels":true,"excludePrivate":false,"retentionDays":14,"contentTtlHours":12,"includedChannelIds":[],"excludedChannelIds":["%d"],"sources":{"embeds":true,"attachmentNames":false,"forumTags":true,"scheduledEvents":false}}"""
								.formatted(CH_NO_BOT)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.policy.sources.embeds").value(true))
				.andExpect(jsonPath("$.policy.sources.forumTags").value(true))
				.andExpect(jsonPath("$.policy.sources.attachmentNames").value(false));
		org.assertj.core.api.Assertions.assertThat(guilds.policy(GUILD_ID).sources())
				.isEqualTo(new app.attention.guild.GuildPolicy.Sources(true, false, true, false));

		// Stale version returns 409 CONFLICT
		mvc.perform(put("/api/servers/{g}/admin/policy", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"version":1,"intelligenceEnabled":false,"allowDm":true,"allowModel":false,"confirmModelNotice":false,"allChannels":false,"excludePrivate":true,"retentionDays":30,"contentTtlHours":24,"includedChannelIds":[],"excludedChannelIds":[]}"""))
				.andExpect(status().isConflict());

		// Server topics CRUD
		mvc.perform(put("/api/servers/{g}/admin/topics/{id}", GUILD_ID, "qa")
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"words":"staging, regression"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value("qa"));

		// Role sharing blocks @everyone and allows @QA
		mvc.perform(post("/api/servers/{g}/admin/shares", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"channelId":"%d","roleId":"%d"}""".formatted(CH_INCIDENTS, ROLE_EVERYONE)))
				.andExpect(status().isBadRequest());

		mvc.perform(post("/api/servers/{g}/admin/shares", GUILD_ID)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"channelId":"%d","roleId":"%d"}""".formatted(CH_INCIDENTS, ROLE_QA)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].channelName").value("incidents"))
				.andExpect(jsonPath("$[0].roleName").value("QA"));

		mvc.perform(delete("/api/servers/{g}/admin/shares/{ch}/{r}", GUILD_ID, CH_INCIDENTS, ROLE_QA)
						.cookie(ownerCookie)
						.header("X-Requested-With", "AttentionWeb"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
	}

	private Cookie devSignIn(long userId, String username) throws Exception {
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
