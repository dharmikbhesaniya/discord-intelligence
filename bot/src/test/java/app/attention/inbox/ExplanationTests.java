package app.attention.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import app.attention.attention.DecisionView;
import app.attention.delivery.DeliveryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** DEV-23 (R-UI-01…03, 05): "Why?" says what really happened, what would have happened otherwise, and who decided. */
class ExplanationTests {

	static DecisionView decision(String outcome, List<String> reasons) {
		return new DecisionView(UUID.randomUUID(), UUID.randomUUID(), 1, 2, outcome, new BigDecimal("0.900"),
				Map.of("event_type", "INCIDENT", "R", 0.8, "U", 0.9, "A", 0.6, "X", 0.6, "C", 0.9), reasons, 2, "rules", OffsetDateTime.now());
	}

	static Optional<DeliveryService.DeliveryStatus> delivery(String status, String lastError, boolean combined) {
		return Optional.of(new DeliveryService.DeliveryStatus(status, lastError, combined));
	}

	@Test
	void aDmCancelledBeforeSendingIsNotCalledNotified_DEV23() {
		String why = Explanations.explain(decision("IMMEDIATE", List.of("SCORE_IMMEDIATE", "TOPIC:redis")),
				delivery("CANCELLED", "RESOLVED_BEFORE_SEND", false));
		assertThat(why).contains("a DM was planned but not sent", "the problem was reported fixed before it went out")
				.doesNotContain("(notified right away)");
	}

	@Test
	void eachWayADmCanEndIsSaid_DEV23() {
		var d = decision("IMMEDIATE", List.of("SCORE_IMMEDIATE", "TOPIC:redis"));
		assertThat(Explanations.explain(d, delivery("FAILED_DM_CLOSED", "CANNOT_SEND_TO_USER", false))).contains("Discord refused the DM");
		assertThat(Explanations.explain(d, delivery("PENDING", null, false))).contains("(a DM is on its way)");
		assertThat(Explanations.explain(d, delivery("SENT", null, true))).contains("(notified right away, in one DM together with other alerts)");
		assertThat(Explanations.explain(d, delivery("CANCELLED", "NOT_OPTED_IN", false))).contains("you had paused or left");
		assertThat(Explanations.explain(d, delivery("DEAD", "INVALID_MESSAGE", false))).contains("couldn't be delivered");
	}

	@Test
	void aHeldBackItemSaysItWouldHaveBeenADm_DEV23() {
		String why = Explanations.explain(decision("DIGEST", List.of("SCORE_IMMEDIATE", "QUIET_HOURS_DEFERRED", "TOPIC:redis")), Optional.empty());
		assertThat(why).contains("(added to your daily digest)", "it would have been a DM right away, but it arrived during your quiet hours")
				.doesNotContain("the score was high enough to notify you right away");
	}

	@Test
	void nativePingsAndNeverRulesAreExplained_DEV23() {
		assertThat(Explanations.explain(decision("SUPPRESS", List.of("NATIVE_PING_DUPLICATE", "MENTIONED")), Optional.empty()))
				.contains("Discord itself already notified you about the mention");
		assertThat(Explanations.explain(decision("SUPPRESS", List.of("RULE_NEVER")), Optional.empty()))
				.contains("one of your own “never” settings matched");
		assertThat(Explanations.explain(decision("IMMEDIATE", List.of("SCORE_IMMEDIATE", "MENTIONED")), delivery("SENT", null, false)))
				.contains("this DM is the bot's own alert, separate from Discord's ping");
	}

	/** Every reason the decision table can give has words of its own, so no "Why?" ends with an empty decision line. */
	@ParameterizedTest
	@ValueSource(strings = { "SCORE_IMMEDIATE", "SCORE_DIGEST", "SCORE_INBOX", "SCORE_SUPPRESS", "RULE_ALWAYS", "RULE_NEVER",
			"NATIVE_PING_DUPLICATE", "LOW_SIGNIFICANCE_CAP", "LOW_CONFIDENCE_DEFERRED", "BACKFILL_DEFERRED", "QUIET_HOURS_DEFERRED",
			"COOLDOWN_MERGED", "HOURLY_CAP_DEFERRED", "DELIVERY_MODE_DEFERRED", "QUIET_MODE_INBOX", "RELEVANCE_FLOOR_INBOX",
			"RELEVANCE_FLOOR_DIGEST", "CANDIDATE_OVERFLOW", "EDIT_ALREADY_NOTIFIED", "AI_CLOSE_CALL_UP", "AI_CLOSE_CALL_DOWN",
			"AI_CLOSE_CALL_PENDING" })
	void everyReasonHasWords_DEV23(String code) {
		String why = Explanations.explain(decision("INBOX", List.of(code)), Optional.empty());
		String line = why.lines().filter(l -> l.startsWith("Decision: ")).findFirst().orElseThrow();
		assertThat(line.length()).as(code).isGreaterThan("Decision: ".length() + 5);
	}
}
