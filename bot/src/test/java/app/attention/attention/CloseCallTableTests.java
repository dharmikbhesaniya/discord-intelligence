package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/**
 * P69: a close call (score within the band of the DM line, 0.85) may be moved one step by Jev's answer — before the
 * downgrades, so quiet hours, caps, cooldowns, confidence and delivery modes still apply — and never down for an
 * outage, a direct mention or an always-notify rule. {@code decide(in)} itself is unchanged (golden cases).
 */
class CloseCallTableTests {

	static final DecisionTable TABLE = new DecisionTable(new Policy());
	static final double BAND = 0.05;

	/** A member matched by their own keyword (R 0.8, X 0.8) on a message of this type and urgency. */
	static DecisionInput keyword(String type, double urgency) {
		return input(type, urgency, 0.9, 0.8, 0.8, false, false, false, "IMMEDIATE");
	}

	static DecisionInput input(String type, double urgency, double confidence, double relevance, double explicit, boolean mentioned,
			boolean always, boolean quietHours, String mode) {
		return new DecisionInput(type, urgency, 0, confidence, relevance, explicit, 1, false, false, "OPTED_IN", true, false, always, mentioned,
				false, quietHours, false, false, mode);
	}

	@Test
	void justUnderTheLineMovesUpWhenJevSaysNow() {
		DecisionInput in = keyword("DEADLINE", 0.8);
		DecisionResult base = TABLE.decide(in);
		assertThat(base.outcome()).isEqualTo(Outcome.DIGEST);
		assertThat(base.score()).isEqualByComparingTo(new BigDecimal("0.800"));
		assertThat(TABLE.closeCall(in, BAND)).isTrue();
		DecisionResult up = TABLE.decide(in, DecisionTable.Nudge.UP, BAND);
		assertThat(up.outcome()).isEqualTo(Outcome.IMMEDIATE);
		assertThat(up.reasons()).containsExactly("SCORE_DIGEST", "AI_CLOSE_CALL_UP");
		assertThat(TABLE.decide(in, DecisionTable.Nudge.NONE, BAND)).isEqualTo(base);
	}

	@Test
	void justOverTheLineMovesDownWhenJevSaysItCanWait() {
		DecisionInput in = keyword("DEADLINE", 1.0);
		assertThat(TABLE.decide(in).outcome()).isEqualTo(Outcome.IMMEDIATE);
		assertThat(TABLE.closeCall(in, BAND)).isTrue();
		DecisionResult down = TABLE.decide(in, DecisionTable.Nudge.DOWN, BAND);
		assertThat(down.outcome()).isEqualTo(Outcome.DIGEST);
		assertThat(down.reasons()).containsExactly("SCORE_IMMEDIATE", "AI_CLOSE_CALL_DOWN");
	}

	@Test
	void anUpStillWaitsForQuietHoursConfidenceAndDeliveryMode() {
		for (DecisionInput in : new DecisionInput[] { input("DEADLINE", 0.8, 0.9, 0.8, 0.8, false, false, true, "IMMEDIATE"),
				input("DEADLINE", 0.8, 0.6, 0.8, 0.8, false, false, false, "IMMEDIATE"),
				input("DEADLINE", 0.8, 0.9, 0.8, 0.8, false, false, false, "IMPORTANT_ONLY"),
				input("DEADLINE", 0.8, 0.9, 0.8, 0.8, false, false, false, "QUIET") }) {
			assertThat(TABLE.decide(in, DecisionTable.Nudge.UP, BAND).outcome()).as(in.toString()).isNotEqualTo(Outcome.IMMEDIATE);
			assertThat(TABLE.closeCall(in, BAND)).as("asking would change nothing: " + in).isFalse();
		}
		assertThat(TABLE.decide(input("DEADLINE", 0.8, 0.9, 0.8, 0.8, false, false, true, "IMMEDIATE"), DecisionTable.Nudge.UP, BAND).reasons())
				.containsExactly("SCORE_DIGEST", "AI_CLOSE_CALL_UP", "QUIET_HOURS_DEFERRED");
	}

	@Test
	void outagesMentionsAndAlwaysRulesAreNeverMovedDown() {
		DecisionInput outage = keyword("INCIDENT", 1.0);
		DecisionInput mentioned = input("DEADLINE", 0.9, 0.9, 1.0, 0.6, true, false, false, "IMMEDIATE");
		DecisionInput always = input("DEADLINE", 0.2, 0.9, 0.8, 1.0, false, true, false, "IMMEDIATE");
		for (DecisionInput in : new DecisionInput[] { outage, mentioned, always }) {
			assertThat(TABLE.decide(in).outcome()).as(in.toString()).isEqualTo(Outcome.IMMEDIATE);
			assertThat(TABLE.decide(in, DecisionTable.Nudge.DOWN, BAND).outcome()).as(in.toString()).isEqualTo(Outcome.IMMEDIATE);
			assertThat(TABLE.closeCall(in, BAND)).as(in.toString()).isFalse();
		}
	}

	@Test
	void outsideTheBandNothingMoves() {
		DecisionInput below = keyword("DEADLINE", 0.78);                    // 0.791
		DecisionInput above = input("DEADLINE", 1.0, 0.9, 1.0, 0.8, false, false, false, "IMMEDIATE");   // 0.960
		for (DecisionInput in : new DecisionInput[] { below, above }) {
			assertThat(TABLE.closeCall(in, BAND)).as(in.toString()).isFalse();
			assertThat(TABLE.decide(in, DecisionTable.Nudge.UP, BAND)).isEqualTo(TABLE.decide(in));
			assertThat(TABLE.decide(in, DecisionTable.Nudge.DOWN, BAND)).isEqualTo(TABLE.decide(in));
		}
	}

	/** DEV-16 (R-AI-09, 11): a critical alert is never held behind Jev, even just under the DM line where UP would be allowed. */
	@Test
	void aCriticalAlertIsNeverACloseCall_DEV16() {
		DecisionInput outage = input("INCIDENT", 0.95, 0.9, 0.8, 0.6, false, false, false, "IMMEDIATE");
		assertThat(TABLE.decide(outage).score()).isEqualByComparingTo(new BigDecimal("0.828"));
		assertThat(TABLE.decide(outage).outcome()).isEqualTo(Outcome.DIGEST);
		assertThat(TABLE.closeCall(outage, BAND)).isFalse();
	}
}
