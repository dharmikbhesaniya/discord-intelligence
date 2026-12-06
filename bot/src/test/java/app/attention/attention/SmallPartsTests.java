package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

class SmallPartsTests {

	@Test
	void quietHoursHandleOvernightRangesAndTimeZones() {
		Instant midnightUtc = Instant.parse("2026-12-07T00:30:00Z");
		assertThat(QuietHours.inside(LocalTime.of(23, 0), LocalTime.of(8, 0), "UTC", midnightUtc)).isTrue();
		assertThat(QuietHours.inside(LocalTime.of(23, 0), LocalTime.of(8, 0), "UTC", Instant.parse("2026-12-07T12:00:00Z"))).isFalse();
		assertThat(QuietHours.inside(LocalTime.of(9, 0), LocalTime.of(17, 0), "UTC", Instant.parse("2026-12-07T10:00:00Z"))).isTrue();
		// 00:30 UTC is 06:00 in Kolkata: inside 23:00–08:00 there too.
		assertThat(QuietHours.inside(LocalTime.of(23, 0), LocalTime.of(8, 0), "Asia/Kolkata", midnightUtc)).isTrue();
		assertThat(QuietHours.inside(null, null, "UTC", midnightUtc)).isFalse();
	}

	@Test
	void resolutionMessagesAreRecognised() {
		assertThat(ClusterService.resolves("Update: Redis back up, error rate normal")).isTrue();
		assertThat(ClusterService.resolves("Incident resolved, thanks all")).isTrue();
		assertThat(ClusterService.resolves("Redis is down")).isFalse();
		assertThat(ClusterService.resolves(null)).isFalse();
	}
}
