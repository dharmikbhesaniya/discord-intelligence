package app.attention.understanding;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * P68, P69: Jev makes the judgment calls (second opinion, matching by meaning, close calls); the writer (Claude or
 * ChatGPT) writes rule drafts and summaries; the rules stay in charge. Both are scripted; nothing leaves the machine.
 */

/** AI help: close calls near the DM line (P69). */
class AiCloseCallTests extends AiTestSupport {
	// --- close calls (P69) ------------------------------------------------------------------------------------------

	static final String DESIGN_UNCLEAR = "the design review thing is acting weird again";
	static final String DESIGN_LABEL = "the word “design review”";

	/**
	 * Jev's second opinion for the unclear message: a deadline at this urgency. The designer follows the words "design
	 * review" (score 0.800 at urgency 0.8, 0.890 at 1.0) and here wants DMs right away, so the DM line matters.
	 */
	void jevSaysDeadline(double urgency) {
		jev.answer = new DecisionModel.ModelSignals("DEADLINE", urgency, 0.0, 0.9, "jev-1.16.0");
		jdbc.sql("update member_enrollment set delivery_mode = 'IMMEDIATE' where user_id = ?").param(g.member("p-designer")).update();
		optedInCache.clear();
	}



	/** DEV-16 (R-AI-12): while Jev is being asked, the held member's item is not offered to the digest. */
	@Test
	void aHeldItemIsNotInTheDigestWhileJevIsAsked_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		java.util.concurrent.atomic.AtomicInteger inDigest = new java.util.concurrent.atomic.AtomicInteger(-1);
		jev.onCloseCall = () -> inDigest.set(decisionQueries.pendingDigest(g.guildId, designer).size());
		post("general", DESIGN_UNCLEAR);
		assertThat(jev.closeCallRequests).hasSize(1);
		assertThat(inDigest.get()).as("held, so not yet a digest item").isZero();
	}

	/** DEV-16 (R-AI-12, 13): an item still held after 2 minutes (lost settle) falls back to the digest — the rules' outcome. */
	@Test
	void aHeldItemNobodySettledFallsBackToTheDigest_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		long msg = post("general", DESIGN_UNCLEAR);                         // Jev unsure (0.5): stays a digest item
		jdbc.sql("""
				update decision set reason_codes = array_append(reason_codes, 'AI_CLOSE_CALL_PENDING'), created_at = now() - interval '1 minute'
				where user_id = ? and event_id = (select event_id from source_event where message_id = ?)""").params(designer, msg).update();
		assertThat(decisionQueries.pendingDigest(g.guildId, designer)).as("still being settled").isEmpty();
		jdbc.sql("update decision set created_at = now() - interval '3 minutes' where user_id = ?").param(designer).update();
		assertThat(decisionQueries.pendingDigest(g.guildId, designer)).as("nobody settled it: fall back").hasSize(1);
	}

	/** DEV-16 (R-AI-12): once a held item went out in a digest, a late "now" from Jev doesn't send a DM on top. */
	@Test
	void aLateSettleAfterTheDigestChangesNothing_DEV16() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		jev.onCloseCall = () -> jdbc.sql("update decision set digested_at = now() where user_id = ?").param(designer).update();
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).isEqualTo("DIGEST");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(designer);
	}

	@Test
	void justUnderTheDmLineJevCanSayItNeedsAttentionNow() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(0.8);                                                // keyword member: score 0.800, a digest item
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).as(reasons(msg, designer) + " asked " + jev.closeCallRequests).isEqualTo("IMMEDIATE");
		assertThat(reasons(msg, designer)).contains("SCORE_DIGEST", "AI_CLOSE_CALL_UP", "KEYWORD:design review")
				.doesNotContain("AI_CLOSE_CALL_PENDING");
		assertThat(jev.closeCallRequests).as("one close-call call per message").hasSize(1);
		assertThat(jev.closeCallRequests.getFirst()).contains(DESIGN_LABEL).hasSizeLessThanOrEqualTo(Understanding.MAX_CLOSE_CALLS);
		assertThat(jev.closeCallRequests.toString()).as("never who").doesNotContain(String.valueOf(designer));
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(designer);
	}

	@Test
	void justOverTheDmLineJevCanSayItCanWait() {
		allowAi();
		long designer = g.member("p-designer");
		jevSaysDeadline(1.0);                                                // score 0.890, a DM by the rules
		jev.nowYes.put(DESIGN_LABEL, 0.1);
		long msg = post("general", DESIGN_UNCLEAR);
		assertThat(outcome(msg, designer)).isEqualTo("DIGEST");
		assertThat(reasons(msg, designer)).contains("SCORE_IMMEDIATE", "AI_CLOSE_CALL_DOWN");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).doesNotContain(designer);
	}

	@Test
	void whenJevCantAnswerACloseCallTheRulesDecide() {
		allowAi();
		long designer = g.member("p-designer");
		jev.failCloseCalls = true;
		jevSaysDeadline(1.0);
		long over = post("general", DESIGN_UNCLEAR);
		jevSaysDeadline(0.8);
		long under = post("general", DESIGN_UNCLEAR + " (2)");
		assertThat(outcome(over, designer)).as("still the DM the rules chose").isEqualTo("IMMEDIATE");
		assertThat(outcome(under, designer)).isEqualTo("DIGEST");
		assertThat(reasons(over, designer) + reasons(under, designer)).doesNotContain("AI_CLOSE_CALL");
		dispatcher.dispatchOnce();
		assertThat(dms.recipients()).contains(designer);
	}

	@Test
	void otherMembersDmsAreQueuedBeforeJevIsAskedAboutACloseCall() {
		allowAi();
		long backend = g.member("p-backend");
		profiles.setKeywords(g.guildId, backend, List.of(), List.of("design review"));
		java.util.concurrent.atomic.AtomicLong queuedWhenAsked = new java.util.concurrent.atomic.AtomicLong(-1);
		jev.onCloseCall = () -> queuedWhenAsked.set(count(jdbc, "select count(*) from delivery_outbox where user_id = " + backend));
		jevSaysDeadline(0.8);
		jev.nowYes.put(DESIGN_LABEL, 0.9);
		post("general", DESIGN_UNCLEAR);
		assertThat(jev.closeCallRequests).hasSize(1);
		assertThat(queuedWhenAsked).as("the always-notify member's DM didn't wait for Jev").hasValue(1);
	}

	@Test
	void outagesAreNeverSentToJevAsCloseCalls() {
		allowAi();
		long backend = g.member("p-backend");
		jev.answer = new DecisionModel.ModelSignals("INCIDENT", 1.0, 0.33, 0.9, "jev-1.16.0");
		long msg = post("incidents", "redis " + UNCLEAR);
		assertThat(outcome(msg, backend)).isEqualTo("IMMEDIATE");
		assertThat(jev.closeCallRequests).as("an outage DM is never taken back").isEmpty();
	}
}
