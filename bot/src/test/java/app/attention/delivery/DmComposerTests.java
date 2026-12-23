package app.attention.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class DmComposerTests {

	@Test
	void explainsTheTopReasonsInPlainWords() {
		String why = DmComposer.explain(List.of("SCORE_IMMEDIATE", "TOPIC:redis", "CHANNEL_HIGH", "EVENT_TYPE:INCIDENT", "KEYWORD:checkout"));
		assertThat(why).isEqualTo("topic redis, you marked this channel important, you follow incidents & outages");
	}

	@Test
	void previewIsShortQuotedAndCannotPingAnyone_V_DLV_05() {
		String text = DmComposer.compose("INCIDENT", "Acme", 1, null, "@everyone " + "x".repeat(500), List.of("TOPIC:redis"));
		assertThat(text).contains("@​everyone").doesNotContain("@everyone");
		String quoted = text.lines().filter(l -> l.startsWith("> ")).findFirst().orElseThrow();
		assertThat(quoted.length()).isLessThanOrEqualTo(2 + DmComposer.PREVIEW_CHARS + 1);
		assertThat(text).startsWith("🔴 **Incidents & outages** in <#1> · Acme");
	}

	@Test
	void expiredTextIsSaidPlainly() {
		assertThat(DmComposer.compose("MEETING", "Acme", 1, 2L, null, List.of())).contains("<#2>", "no longer stored", "it matched your settings");
	}

	@Test
	void globalBucketLimitsBursts() {
		Dispatcher.TokenBucket bucket = new Dispatcher.TokenBucket(3);
		assertThat(bucket.tryTake()).isTrue();
		assertThat(bucket.tryTake()).isTrue();
		assertThat(bucket.tryTake()).isTrue();
		assertThat(bucket.tryTake()).isFalse();
	}

	@Test
	void headlineAndQuotedTextLinkToTheExactMessage() {
		String url = "https://discord.com/channels/1/2/3";
		String text = DmComposer.compose("INCIDENT", "Acme", 2, null, "API is down\nsee [docs](https://evil.example) @here", List.of("TOPIC:api"), url);
		assertThat(text).contains("**[Incidents & outages](<" + url + ">)** in <#2>");
		assertThat(text).contains("> [API is down](<" + url + ">)");
		assertThat(text).as("member text can't add its own link or ping").doesNotContain("[docs](https://evil.example)").contains("@\u200bhere");
		assertThat(text.lines().filter(l -> l.startsWith("> ")).allMatch(l -> l.endsWith("(<" + url + ">)"))).isTrue();
	}

	@Test
	void aDmJevMovedUpSaysSoFirst_P69() {
		assertThat(DmComposer.explain(java.util.List.of("SCORE_DIGEST", "AI_CLOSE_CALL_UP", "KEYWORD:design review", "MEANING:Customer complaints")))
				.isEqualTo("Jev judged it needs your attention now, keyword “design review”, it's about “Customer complaints” (matched by Jev)");
	}

	/** DEV-10: a DM shows the key facts of the message, as written. */
	@org.junit.jupiter.api.Test
	void aDmShowsTheKeyFacts_DEV10() {
		String dm = DmComposer.compose("DEADLINE", "Acme", 1, null, "Deadline Friday 5pm IST, submit the design file.", java.util.List.of("EVENT_TYPE:DEADLINE"));
		org.assertj.core.api.Assertions.assertThat(dm).contains("📌 Deadline: Friday 5pm IST");
		String plain = DmComposer.compose("INCIDENT", "Acme", 1, null, "Production Redis is down", java.util.List.of("EVENT_TYPE:INCIDENT"));
		org.assertj.core.api.Assertions.assertThat(plain).doesNotContain("📌");
	}

	/** DEV-10 + DEV-04: a shared alert never shows facts (they come from text the member can't open). */
	@org.junit.jupiter.api.Test
	void aSharedAlertShowsNoFacts_DEV10() {
		org.assertj.core.api.Assertions.assertThat(DmComposer.composeShared("DEADLINE", "Acme", "hr-private",
				java.util.List.of("SHARED_ALERT:1", "EVENT_TYPE:DEADLINE"))).doesNotContain("📌");
	}

	/** DEV-20 (R-DEL-05): a message of many short lines (each quoted line is a link) still fits one Discord message. */
	@Test
	void aManyLineMessageStillFitsOneDiscordMessage_DEV20() {
		String url = "https://discord.com/channels/123456789012345678/123456789012345678/123456789012345678";
		String lines = "Production Redis is down\n" + "- ok\n".repeat(60);
		String text = DmComposer.compose("INCIDENT", "A server with a rather long name", 123456789012345678L, null, lines,
				List.of("TOPIC:redis"), url, "Redis is down and checkout fails; the team is rolling back the last deploy now.");
		assertThat(text.length()).isLessThanOrEqualTo(DmComposer.MAX_CHARS);
		assertThat(text).contains("Production Redis is down", "**[Incidents & outages](<" + url + ">)**");
	}

	/** DEV-20 (R-DEL-06): a combined DM takes only the items that fit; the rest stay queued for the next one. */
	@Test
	void aCombinedDmTakesOnlyTheItemsThatFit_DEV20() {
		String url = "https://discord.com/channels/123456789012345678/123456789012345678/123456789012345678";
		String main = "x".repeat(1500);
		List<DmComposer.Item> items = java.util.stream.IntStream.range(0, 5)
				.mapToObj(i -> new DmComposer.Item("INCIDENT", 123456789012345678L, null, "payments API down ".repeat(10), url, false)).toList();
		DmComposer.Combined c = DmComposer.combine(main, items);
		assertThat(c.text().length()).isLessThanOrEqualTo(DmComposer.MAX_CHARS);
		assertThat(c.included()).isBetween(1, 4);
		assertThat(c.text()).contains("Also urgent (" + c.included() + " more)");
		assertThat(c.text().split("\n• ", -1)).hasSize(c.included() + 1);
		assertThat(DmComposer.combine("short", items).included()).isEqualTo(5);
	}
}
