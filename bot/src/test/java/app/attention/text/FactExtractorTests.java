package app.attention.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** DEV-10: facts as written in the message — never a guessed date, time or time zone. */
class FactExtractorTests {

	@Test
	void aMovedMeetingKeepsOldAndNewTime_R_LANG_01() {
		MessageFacts f = FactExtractor.extract("Meeting moved from 3pm to 5pm IST tomorrow.");
		assertThat(f.movedFrom()).isEqualTo("3pm");
		assertThat(f.movedTo()).isEqualTo("5pm IST tomorrow");
		assertThat(f.line()).contains("Moved: 3pm → 5pm IST tomorrow").doesNotContain("not stated");
	}

	@Test
	void aDeadlineKeepsItsTimeZone_R_LANG_02() {
		MessageFacts f = FactExtractor.extract("Deadline Friday 5pm IST, submit the design file.");
		assertThat(f.deadline()).isEqualTo("Friday 5pm IST");
		assertThat(f.line()).contains("Deadline: Friday 5pm IST").doesNotContain("not stated");
	}

	@Test
	void anAmbiguousDeadlineSaysWhatIsMissing_R_LANG_03() {
		MessageFacts f = FactExtractor.extract("Deadline at 5");
		assertThat(f.deadline()).isEqualTo("at 5");
		assertThat(f.line()).contains("Deadline: at 5").contains("day not stated", "am/pm not stated", "time zone not stated");
	}

	@Test
	void anExplicitOwnerAndActionItem_R_LANG_05() {
		MessageFacts f = FactExtractor.extract("Action item: C owns Redis config; next meeting on Monday.");
		assertThat(f.owner()).isEqualTo("C");
		assertThat(f.action()).isEqualTo("C owns Redis config");
		assertThat(f.when()).isEqualTo("Monday");
	}

	@Test
	void aPostponedReleaseMarksTheOldDate_R_LANG_06() {
		MessageFacts f = FactExtractor.extract("Release postponed to next week, old Friday date no longer valid.");
		assertThat(f.postponed()).isTrue();
		assertThat(f.movedTo()).isEqualTo("next week");
		assertThat(f.line()).contains("Postponed to: next week", "earlier date no longer valid");
	}

	@Test
	void aCancellation() {
		assertThat(FactExtractor.extract("Tomorrow's design review is cancelled").cancelled()).isTrue();
	}

	/** No invented facts: no owner without an explicit owner, no time without a time, no deadline from "by the way". */
	@ParameterizedTest
	@ValueSource(strings = { "Production Redis is down, checkout API returning 500 errors for everyone", "lol good morning everyone",
			"by the way, the docs are updated", "fixed 3 bugs today", "Can you review the API PR?", "@B can you review API PR before lunch?" })
	void nothingIsInvented(String text) {
		MessageFacts f = FactExtractor.extract(text);
		assertThat(f.owner()).as(text).isNull();
		assertThat(f.movedFrom()).as(text).isNull();
		assertThat(f.cancelled()).as(text).isFalse();
		assertThat(f.line()).as(text).doesNotContain("Deadline: by the way");
	}

	@Test
	void nothingAtAllForPlainMessages() {
		assertThat(FactExtractor.extract("Production Redis is down, checkout API returning 500 errors for everyone").isEmpty()).isTrue();
		assertThat(FactExtractor.extract(null).isEmpty()).isTrue();
	}

	@Test
	void factsCantPingAnyone() {
		assertThat(FactExtractor.extract("Owner: @everyone, deadline Friday 5pm UTC").line()).doesNotContain("@everyone");
	}
}
