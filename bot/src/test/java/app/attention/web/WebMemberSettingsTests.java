package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** Web dashboard: a member opts in and edits their own settings, rules and kinds. */
class WebMemberSettingsTests extends WebTestSupport {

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
}
