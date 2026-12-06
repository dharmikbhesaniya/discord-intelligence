package app.attention.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.attention.discordadapter.UserError;
import org.junit.jupiter.api.Test;

class ScheduleTests {

	@Test
	void parsesAValidSchedule() {
		Schedule s = Schedule.parse(" 17:00 ", "23:00-08:00", "Europe/Berlin", " 6 ");
		assertThat(s.digestTime()).hasToString("17:00");
		assertThat(s.quietStart()).hasToString("23:00");
		assertThat(s.quietEnd()).hasToString("08:00");
		assertThat(s.timezone()).isEqualTo("Europe/Berlin");
		assertThat(s.hourlyCap()).isEqualTo(6);
	}

	@Test
	void emptyQuietHoursMeansNone() {
		Schedule s = Schedule.parse("17:00", "", "UTC", "6");
		assertThat(s.quietStart()).isNull();
		assertThat(s.quietEnd()).isNull();
	}

	@Test
	void rejectsBadInput_V_CFG_03() {
		assertThatThrownBy(() -> Schedule.parse("5pm", "", "UTC", "6")).isInstanceOf(UserError.class).hasMessageContaining("Digest time");
		assertThatThrownBy(() -> Schedule.parse("17:00", "23:00", "UTC", "6")).isInstanceOf(UserError.class).hasMessageContaining("Quiet hours");
		assertThatThrownBy(() -> Schedule.parse("17:00", "08:00-08:00", "UTC", "6")).isInstanceOf(UserError.class);
		assertThatThrownBy(() -> Schedule.parse("17:00", "", "Mars/Olympus", "6")).isInstanceOf(UserError.class).hasMessageContaining("time zone");
		assertThatThrownBy(() -> Schedule.parse("17:00", "", "UTC", "0")).isInstanceOf(UserError.class);
		assertThatThrownBy(() -> Schedule.parse("17:00", "", "UTC", "31")).isInstanceOf(UserError.class);
		assertThatThrownBy(() -> Schedule.parse("17:00", "", "UTC", "six")).isInstanceOf(UserError.class);
	}
}
