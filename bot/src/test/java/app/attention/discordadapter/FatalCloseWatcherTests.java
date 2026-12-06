package app.attention.discordadapter;

import static org.assertj.core.api.Assertions.assertThat;

import net.dv8tion.jda.api.requests.CloseCode;
import org.junit.jupiter.api.Test;

class FatalCloseWatcherTests {

	@Test
	void retryableCodesAreNotFatal() {
		assertThat(FatalCloseWatcher.FATAL).doesNotContain(CloseCode.RECONNECT, CloseCode.GRACEFUL_CLOSE,
				CloseCode.SESSION_TIMEOUT, CloseCode.RATE_LIMITED);
	}

	@Test
	void misconfigurationCodesAreFatalWithAnActionableHint() {
		assertThat(FatalCloseWatcher.FATAL).contains(CloseCode.AUTHENTICATION_FAILED, CloseCode.DISALLOWED_INTENTS);
		assertThat(FatalCloseWatcher.hint(CloseCode.DISALLOWED_INTENTS)).contains("MESSAGE CONTENT");
		assertThat(FatalCloseWatcher.hint(CloseCode.AUTHENTICATION_FAILED)).contains("DISCORD_BOT_TOKEN");
	}
}
