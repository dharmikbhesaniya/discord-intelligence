package app.attention.events;

import static app.attention.events.Messages.BACKEND_CH;
import static app.attention.events.Messages.RANDOM_CH;
import static app.attention.events.Messages.bot;
import static app.attention.events.Messages.message;
import static app.attention.events.Messages.system;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import app.attention.events.IngestGate.Context;
import app.attention.events.IngestGate.Verdict;
import org.junit.jupiter.api.Test;

class IngestGateTests {

	static final Context OK = new Context(true, Set.of(BACKEND_CH)::contains, true, 3, Set.of(77L));
	final IncomingMessage msg = message(1, BACKEND_CH, "Redis is down");

	@Test
	void storesAHumanMessageInAnIncludedChannel() {
		assertThat(IngestGate.check(msg, OK)).isEqualTo(Verdict.STORE);
	}

	@Test
	void dropsBotsAndUnknownWebhooks_V_ING_01() {
		assertThat(IngestGate.check(bot(msg, true, null), OK)).isEqualTo(Verdict.DROP_BOT);
		assertThat(IngestGate.check(bot(msg, true, 55L), OK)).isEqualTo(Verdict.DROP_BOT);
		assertThat(IngestGate.check(bot(msg, true, 77L), OK)).as("allow-listed webhook").isEqualTo(Verdict.STORE);
	}

	@Test
	void dropsSystemMessages_V_ING_02() {
		assertThat(IngestGate.check(system(msg), OK)).isEqualTo(Verdict.DROP_SYSTEM_MESSAGE);
	}

	@Test
	void dropsWhenTheServerIsOff_V_ING_03() {
		assertThat(IngestGate.check(msg, new Context(false, Set.of(BACKEND_CH)::contains, true, 3, Set.of()))).isEqualTo(Verdict.DROP_GUILD_INACTIVE);
	}

	@Test
	void dropsChannelsThatAreNotIncluded_V_ING_04() {
		assertThat(IngestGate.check(message(2, RANDOM_CH, "hi"), OK)).isEqualTo(Verdict.DROP_CHANNEL_NOT_INCLUDED);
	}

	@Test
	void threadsInheritTheirParentChannel_V_ING_04() {
		IncomingMessage inThread = new IncomingMessage(msg.guildId(), BACKEND_CH, 999L, 3, msg.authorId(), false, null, false,
				msg.createdAt(), null, "in a thread", java.util.List.of(), java.util.List.of(), false, null, 0, 0, 0, msg.origin());
		assertThat(IngestGate.check(inThread, OK)).isEqualTo(Verdict.STORE);
	}

	@Test
	void dropsWhenTheBotCannotSeeTheChannel_V_ING_05() {
		assertThat(IngestGate.check(msg, new Context(true, Set.of(BACKEND_CH)::contains, false, 3, Set.of()))).isEqualTo(Verdict.DROP_BOT_CANNOT_VIEW);
	}

	@Test
	void keepsOnlyIdsWhenNobodyOptedIn_V_ING_06() {
		assertThat(IngestGate.check(msg, new Context(true, Set.of(BACKEND_CH)::contains, true, 0, Set.of()))).isEqualTo(Verdict.METADATA_ONLY);
	}
}
