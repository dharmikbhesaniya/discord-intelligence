package app.attention.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import app.attention.attention.DecisionView;
import org.junit.jupiter.api.Test;

/** DEV-04: "Why?" on a shared alert names only what the share is allowed to reveal. */
class SharedExplanationTests {

	static DecisionView shared(List<String> reasons) {
		return new DecisionView(UUID.randomUUID(), UUID.randomUUID(), 1, 2, "IMMEDIATE", new BigDecimal("0.900"),
				Map.of("event_type", "INCIDENT", "R", 0.8, "U", 0.9, "A", 0.6, "X", 0.6, "C", 0.9), reasons, 2, "rules", OffsetDateTime.now());
	}

	@Test
	void sharedExplanationNamesNoWordsFromTheHiddenMessage_DEV04() {
		String why = Explanations.explain(shared(List.of("SHARED_ALERT:7", "EVENT_TYPE:INCIDENT", "TOPIC:api", "KEYWORD:layoffs",
				"ALWAYS_KEYWORD:acquisition", "CUSTOM_RULE:“merger” → notify", "CUSTOM_KIND:Legal", "MEANING:payments", "MENTIONED",
				"SCORE_IMMEDIATE")));
		assertThat(why).contains("Incidents & outages", "topic **api**", "share urgent alerts")
				.doesNotContain("layoffs", "acquisition", "merger", "Legal", "payments", "mentioned");
	}

	@Test
	void normalExplanationsAreUnchanged() {
		String why = Explanations.explain(shared(List.of("EVENT_TYPE:INCIDENT", "KEYWORD:layoffs")));
		assertThat(why).contains("keyword **layoffs**");
	}

	/** DEV-19: a DM from a later batch says why it came a little later. */
	@Test
	void aLaterBatchIsExplained_DEV19() {
		String why = Explanations.explain(shared(List.of("EVENT_TYPE:INCIDENT", "CANDIDATE_BATCH:3")));
		assertThat(why).contains("very many members matched, so this was sent in batch 3 of 200 members, about 2 minutes after the first");
	}
}
