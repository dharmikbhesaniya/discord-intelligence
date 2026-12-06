package app.attention.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.Test;

class SetupDraftsTests {

	static class MutableClock extends Clock {
		Instant now = Instant.parse("2026-12-07T08:00:00Z");

		@Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
		@Override public Clock withZone(java.time.ZoneId zone) { return this; }
		@Override public Instant instant() { return now; }
	}

	final MutableClock clock = new MutableClock();
	final SetupDrafts drafts = new SetupDrafts(clock);
	final SetupDrafts.Key key = new SetupDrafts.Key(1, 2);

	@Test
	void separateMenusMergeIntoOneDraft() {
		drafts.update(key, Set.of("redis"), null, null);
		drafts.update(key, null, Set.of("INCIDENT"), null);
		drafts.update(key, null, null, Enrollment.DeliveryMode.DIGEST_ONLY);
		SetupDrafts.Draft d = drafts.take(key);
		assertThat(d.topics()).containsExactly("redis");
		assertThat(d.eventTypes()).containsExactly("INCIDENT");
		assertThat(d.mode()).isEqualTo(Enrollment.DeliveryMode.DIGEST_ONLY);
		assertThat(drafts.take(key)).as("taken once").isNull();
	}

	@Test
	void defaultModeIsImmediate() {
		drafts.update(key, Set.of("redis"), null, null);
		assertThat(drafts.take(key).mode()).isEqualTo(Enrollment.DeliveryMode.IMMEDIATE);
	}

	@Test
	void draftsExpireAfterTenMinutes_V_INT_03() {
		drafts.update(key, Set.of("redis"), null, null);
		clock.now = clock.now.plus(Duration.ofMinutes(11));
		assertThat(drafts.take(key)).isNull();
	}
}
