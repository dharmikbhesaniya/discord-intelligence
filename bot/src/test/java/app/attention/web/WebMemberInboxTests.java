package app.attention.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Web dashboard: the all-servers inbox, follow-ups, search and saved items are the member's own. */
class WebMemberInboxTests extends WebTestSupport {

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
}
