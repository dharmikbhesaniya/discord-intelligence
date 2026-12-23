package app.attention.understanding;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * P68, P69: Jev makes the judgment calls (second opinion, matching by meaning, close calls); the writer (Claude or
 * ChatGPT) writes rule drafts and summaries; the rules stay in charge. Both are scripted; nothing leaves the machine.
 */

/** AI help: summaries, their timeouts and retention, and AI outages. */
class AiSummaryTests extends AiTestSupport {

	/** DEV-18: summaries have their own, longer timeout (6 s by default), not the 3 s meant for Jev's quick judgments. */
	@Test
	void summariesGetTheirOwnTimeout_DEV18() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		assertThat(assist.summarize(g.guildId, 778, LONG_OUTAGE)).isPresent();
		assertThat(writer.lastTimeout).isEqualTo(java.time.Duration.ofSeconds(6));
	}

	/** DEV-17 (R-AI-14): with Jev's key rejected the rules decide alone (no calls), and the writer still summarizes. */
	@Test
	void aRejectedJevKeyStopsJevCallsButNotTheWriter_DEV17() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		try {
			aiHealth.force(ProviderHealth.rejected("HTTP 401"), ProviderHealth.working());
			post("general", UNCLEAR);
			assertThat(jev.understandRequests).as("no call with a rejected key").isEmpty();
			assertThat(assist.summarize(g.guildId, 777, LONG_OUTAGE)).isPresent();
		}
		finally {
			aiHealth.force(null, null);
		}
	}

	// --- summaries -------------------------------------------------------------------------------------------------

	@Test
	void longMessagesGetOneCleanLineInTheDmWrittenOnce() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage breaks **checkout**; on-call rolling back, deploys on hold. "
				+ "See https://evil.example/x and tell @everyone <@123>\"}");
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		String dm = dmTo(g.member("p-backend"));
		assertThat(dm).contains("✨ **In short (AI):** Redis outage breaks checkout; on-call rolling back, deploys on hold.")
				.contains("Production Redis is down")
				.doesNotContain("evil.example", "<@123>", "**checkout**", "@everyone");
		assertThat(dms.recipients()).as("several members were told").hasSizeGreaterThan(1);
		assertThat(writer.asks("summary")).as("summarized once, reused for every member").hasSize(1);
	}

	@Test
	void permissionRevokedDuringAiSummaryPreventsDelivery() {
		allowAi();
		long backend = g.member("p-backend");
		writer.answers.put("summary", a -> {
			access.revoke(backend);
			return "{\"summary\":\"Redis outage, rollback in progress.\"}";
		});
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(writer.asks("summary")).isNotEmpty();
		assertThat(dms.recipients()).doesNotContain(backend);
	}

	@Test
	void quietModeChangedDuringAiSummaryPreventsDelivery() {
		allowAi();
		long backend = g.member("p-backend");
		writer.answers.put("summary", a -> {
			enrollments.setDeliveryMode(g.guildId, backend, app.attention.enrollment.Enrollment.DeliveryMode.QUIET);
			return "{\"summary\":\"Redis outage, rollback in progress.\"}";
		});
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(writer.asks("summary")).isNotEmpty();
		assertThat(dms.recipients()).doesNotContain(backend);
	}


	/** DEV-06: a summary is derived from the message text, so it goes when the message is deleted. */
	@Test
	void aSummaryIsDroppedWhenItsMessageIsDeleted_DEV06() {
		allowAi();
		summaryAnswer();
		assist.summarize(g.guildId, 501, LONG_OUTAGE);
		events.publishEvent(new app.attention.events.MessageDeleted(g.guildId, 501));
		assist.summarize(g.guildId, 501, LONG_OUTAGE);
		assertThat(writer.asks("summary")).as("not served from the cache after the delete").hasSize(2);
	}

	/** DEV-06: a summary is dropped when the bot leaves (and purges) the server. */
	@Test
	void summariesAreDroppedWhenTheServerIsPurged_DEV06() {
		allowAi();
		summaryAnswer();
		assist.summarize(g.guildId, 502, LONG_OUTAGE);
		events.publishEvent(new app.attention.guild.GuildPurged(g.guildId));
		assist.summarize(g.guildId, 502, LONG_OUTAGE);
		assertThat(writer.asks("summary")).hasSize(2);
	}

	/** DEV-06: a summary is kept no longer than the server keeps message text (here 0 hours: not kept at all). */
	@Test
	void aSummaryIsNotKeptLongerThanTheServersTextRetention_DEV06() {
		allowAi();
		summaryAnswer();
		guilds.setRetention(g.guildId, 1, guilds.policy(g.guildId).version(), 30, 0);
		assist.summarize(g.guildId, 503, LONG_OUTAGE);
		assist.summarize(g.guildId, 503, LONG_OUTAGE);
		assertThat(writer.asks("summary")).hasSize(2);
	}

	/** DEV-06 (R-AI-03): once the admin turns AI off, nothing is sent and no earlier summary is shown. */
	@Test
	void turningAiOffStopsSummariesAtOnce_DEV06() {
		allowAi();
		summaryAnswer();
		assertThat(assist.summarize(g.guildId, 505, LONG_OUTAGE)).isPresent();
		guilds.setAllowModel(g.guildId, 1, guilds.policy(g.guildId).version(), false);
		assertThat(assist.summarize(g.guildId, 506, LONG_OUTAGE + " Second report.")).isEmpty();
		assertThat(assist.summarize(g.guildId, 505, LONG_OUTAGE)).as("not even from the cache").isEmpty();
		assertThat(writer.asks("summary")).hasSize(1);
	}

	@Test
	void aSummaryIsReusedWhileTheTextIsKept_DEV06() {
		allowAi();
		summaryAnswer();
		assertThat(assist.summarize(g.guildId, 504, LONG_OUTAGE)).isPresent();
		assertThat(assist.summarize(g.guildId, 504, LONG_OUTAGE)).isPresent();
		assertThat(writer.asks("summary")).as("still one call per message").hasSize(1);
	}

	@Test
	void shortMessagesAndSharedAlertsGetNoSummary_P64() {
		allowAi();
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		long pm = g.member("p-pm");
		guilds.addShare(g.guildId, 1, g.channel("devops"), g.roles.get("pm"));
		post("devops", LONG_OUTAGE);
		post("incidents", "Production Redis is down, checkout API returning 500 errors for everyone");
		dispatcher.dispatchOnce();
		assertThat(dms.sent.stream().filter(s -> s.userId() == pm).map(s -> s.message().text()))
				.as("a shared alert carries no text, so no summary either")
				.anySatisfy(t -> assertThat(t).contains("only a summary is shown").doesNotContain("In short"));
		assertThat(dmTo(g.member("p-devops"))).contains("In short (AI)");
		assertThat(writer.asks("summary")).as("the short message wasn't summarized").hasSize(1);
	}

	// --- outages ---------------------------------------------------------------------------------------------------

	@Test
	void chatGptCanBeTheWriter() {
		allowAi();
		writer.provider = "openai";
		writer.answers.put("summary", a -> "{\"summary\":\"Redis outage, rollback in progress.\"}");
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(dmTo(g.member("p-backend"))).contains("In short (AI):** Redis outage, rollback in progress.");
		assertThat(writer.asks("summary")).hasSize(1);
	}

	@Test
	void anAiOutageLosesNothing_F14() {
		allowAi();
		writer.fail = true;
		jev.mode = ScriptedModel.Mode.FAIL;
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		for (int i = 0; i < 12; i++) {
			post("general", COMPLAINT + " #" + i);
		}
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(count(jdbc, "select count(*) from source_event where processed_at is null")).isZero();
		assertThat(count(jdbc, "select count(*) from decision where model_version <> 'rules'")).isZero();
		assertThat(dmTo(g.member("p-backend"))).contains("Production Redis is down").doesNotContain("In short");
		assertThat(understanding.breakerState()).isEqualTo(CircuitBreaker.State.OPEN);
	}
}
