package app.attention.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Web dashboard: a server owner edits policy, topics and sharing; others are refused. */
class WebAdminTests extends WebTestSupport {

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
}
