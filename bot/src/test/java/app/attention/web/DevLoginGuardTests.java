package app.attention.web;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Dev sign-in impersonates any user id, so it must never run next to a live Discord connection. */
class DevLoginGuardTests {

	@Test
	void devLoginWithLiveDiscordRefusesToStart() {
		assertThatThrownBy(() -> DevLoginGuard.check(true, true)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("WEB_DEV_LOGIN_ENABLED");
	}

	@Test
	void devLoginWithoutDiscordAndLiveDiscordWithoutDevLoginAreFine() {
		assertThatCode(() -> DevLoginGuard.check(true, false)).doesNotThrowAnyException();
		assertThatCode(() -> DevLoginGuard.check(false, true)).doesNotThrowAnyException();
	}
}
