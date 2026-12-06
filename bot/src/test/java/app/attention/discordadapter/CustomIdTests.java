package app.attention.discordadapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CustomIdTests {

	@Test
	void roundTrips() {
		CustomId id = CustomId.parse(CustomId.of("adm", "channels", 7));
		assertThat(id.prefix()).isEqualTo("adm");
		assertThat(id.action()).isEqualTo("channels");
		assertThat(id.arg(0)).isEqualTo("7");
		assertThat(CustomId.parse("attn:setup-save").args()).isEmpty();
	}

	@Test
	void enforcesDiscordsHundredCharacterLimit() {
		assertThatThrownBy(() -> CustomId.of("attn", "x".repeat(100))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsMalformedIds() {
		assertThatThrownBy(() -> CustomId.parse("garbage")).isInstanceOf(IllegalArgumentException.class);
	}
}
