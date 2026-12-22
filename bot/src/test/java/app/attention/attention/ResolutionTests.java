package app.attention.attention;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** DEV-08: a message resolves an incident only when it says, plainly and now, that the problem is over. */
class ResolutionTests {

	@ParameterizedTest
	@ValueSource(strings = { "Redis is fixed, checkout working again", "fixed, we rolled back the bad config", "resolved",
			"all clear, everything is back to normal", "we rolled back and it recovered", "it's back up", "issue resolved ✅",
			"Redis is no longer down, all good", "we had to restart the pods, now resolved" })
	void theseResolve_DEV08(String text) {
		assertThat(ClusterService.resolves(text)).as(text).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Redis is not fixed", "it's not fixed yet", "Is Redis fixed?", "has it recovered?",
			"Redis should be fixed tomorrow", "it will be resolved soon", "Rollback failed; we are not back to normal",
			"> all clear\nstill down", "We thought it was fixed yesterday, but still down now", "fix might work",
			"could be recovered", "hopefully back up in an hour", "once it's fixed we'll post an update", "not resolved, still seeing 500s",
			"the fix didn't work", "rolled back but still failing", "it needs to be fixed before the release" })
	void theseDont_DEV08(String text) {
		assertThat(ClusterService.resolves(text)).as(text).isFalse();
	}
}
