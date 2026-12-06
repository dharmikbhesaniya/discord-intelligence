package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class BackfillPlannerTests {

	static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 7, 12, 0, 0, 0, ZoneOffset.UTC);

	static IncomingMessage at(long id, OffsetDateTime created) {
		IncomingMessage m = Messages.message(id, Messages.BACKEND_CH, "m" + id);
		return new IncomingMessage(m.guildId(), m.channelId(), null, id, m.authorId(), false, null, false, created, null, m.content(),
				List.of(), List.of(), false, null, 0, 0, 0, IncomingMessage.Origin.LIVE);
	}

	@Test
	void keepsOnlyNewerAndRecentMessagesOldestFirstMarkedAsBackfill_F15() {
		List<IncomingMessage> fetched = List.of(at(105, NOW.minusMinutes(5)), at(100, NOW.minusMinutes(50)),
				at(90, NOW.minusMinutes(10)), at(101, NOW.minusMinutes(90)));
		List<IncomingMessage> out = BackfillPlanner.select(fetched, 95, NOW);
		assertThat(out).extracting(IncomingMessage::messageId).containsExactly(100L, 105L);
		assertThat(out).allMatch(m -> m.origin() == IncomingMessage.Origin.BACKFILL);
	}

	@Test
	void capsAtOneHundredPerChannel() {
		List<IncomingMessage> many = new ArrayList<>();
		for (int i = 1; i <= 150; i++) {
			many.add(at(i, NOW.minusMinutes(1)));
		}
		assertThat(BackfillPlanner.select(many, 0, NOW)).hasSize(100).first().extracting(IncomingMessage::messageId).isEqualTo(1L);
	}
}
