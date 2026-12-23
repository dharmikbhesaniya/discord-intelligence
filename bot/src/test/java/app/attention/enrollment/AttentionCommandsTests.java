package app.attention.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.attention.profile.Profile;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.junit.jupiter.api.Test;

class AttentionCommandsTests {

	final AttentionCommands commands = new AttentionCommands(null, null, null, null);

	@Test
	void definesAllSubcommandsAsGuildOnly() {
		var def = commands.definition();
		assertThat(def.getName()).isEqualTo("attention");
		assertThat(def.getContexts()).containsExactly(InteractionContextType.GUILD);
		assertThat(def.getSubcommands()).extracting(SubcommandData::getName).containsExactly(
				"setup", "profile", "topics", "keywords", "channels", "events", "notifications", "pause", "resume", "forget");
	}

	@Test
	void consentTextExplainsDataUseAndHowToLeave_V_ENR_03() {
		assertThat(AttentionCommands.CONSENT).contains("don't guess your interests", "/attention forget", "/attention pause");
	}

	@Test
	void profileSummaryShowsEverySetting() {
		Enrollment e = new Enrollment(1, 2, Enrollment.Status.PAUSED, 1, Enrollment.DeliveryMode.DIGEST_ONLY, LocalTime.of(17, 0),
				"UTC", LocalTime.of(23, 0), LocalTime.of(8, 0), 6, true, true);
		Profile p = new Profile(Set.of("redis"), Set.of("kubernetes"), List.of("checkout"), List.of("sev1"),
				Map.of(10L, Profile.ChannelLevel.HIGH, 11L, Profile.ChannelLevel.IGNORE), Set.of("INCIDENT"));
		String text = AttentionCommands.describe(e, p);
		assertThat(text).contains("paused", "redis", "kubernetes", "checkout", "sev1", "<#10>", "<#11>",
				"Incidents & outages", "Digest only", "23:00–08:00", "max 6");
	}

	@Test
	void deliveryModeLabelsAreShort() {
		for (Enrollment.DeliveryMode m : Enrollment.DeliveryMode.values()) {
			assertThat(AttentionCommands.shortLabel(m)).isNotBlank().doesNotContain("—");
		}
	}

	@Test
	void eventsViewOffersOwnKindsToFollowRemoveAndAdd() {
		var kind = new app.attention.profile.CustomKind(java.util.UUID.randomUUID(), "Customer complaints", List.of("refund", "chargeback"), true);
		Profile p = new Profile(Set.of(), Set.of(), List.of(), List.of(), java.util.Map.of(), Set.of("INCIDENT"), List.of(), List.of(kind));
		assertThat(AttentionCommands.eventsText(p)).contains("Your own kinds", "Customer complaints — refund, chargeback");
		var ids = AttentionCommands.eventsRows(p).stream().flatMap(r -> r.getComponents().stream())
				.map(c -> ((net.dv8tion.jda.api.components.ActionComponent) c).getCustomId()).toList();
		assertThat(ids).containsExactly("attn:events", "attn:kinds-follow", "attn:kind-remove", "attn:kind-preset", "attn:kind-add");
		assertThat(AttentionCommands.eventsText(Profile.empty())).contains("Add your own kind");
	}

	/** DEV-11: /attention events offers the ready-made kinds the member hasn't added yet (at most 5 rows, Discord's limit). */
	@Test
	void eventsViewOffersReadyMadeKinds_DEV11() {
		var jobs = new app.attention.profile.CustomKind(java.util.UUID.randomUUID(), "Job postings", List.of("hiring"), true);
		Profile p = new Profile(Set.of(), Set.of(), List.of(), List.of(), java.util.Map.of(), Set.of(), List.of(), List.of(jobs));
		var rows = AttentionCommands.eventsRows(p);
		assertThat(rows).hasSizeLessThanOrEqualTo(5);
		var preset = rows.stream().flatMap(r -> r.getComponents().stream())
				.filter(c -> c instanceof net.dv8tion.jda.api.components.selections.StringSelectMenu m && m.getCustomId().equals("attn:kind-preset"))
				.map(c -> (net.dv8tion.jda.api.components.selections.StringSelectMenu) c).findFirst().orElseThrow();
		assertThat(preset.getOptions()).extracting(o -> o.getLabel()).contains("Internships").doesNotContain("Job postings");
		assertThat(AttentionCommands.eventsRows(Profile.empty())).hasSizeLessThanOrEqualTo(5);
	}

	@Test
	void notificationsSayWhatHappensWhenYouAreMentioned() {
		Enrollment skip = new Enrollment(1, 2, Enrollment.Status.OPTED_IN, 1, Enrollment.DeliveryMode.IMMEDIATE, LocalTime.of(17, 0),
				"UTC", null, null, 6, true, true);
		Enrollment both = new Enrollment(1, 2, Enrollment.Status.OPTED_IN, 1, Enrollment.DeliveryMode.IMMEDIATE, LocalTime.of(17, 0),
				"UTC", null, null, 6, false, true);
		assertThat(AttentionCommands.notificationsText(skip)).contains("When you're @mentioned, Discord pings you and the bot doesn't DM you again");
		assertThat(AttentionCommands.notificationsText(both)).contains("When you're @mentioned, Discord pings you and the bot DMs you too");
	}
}
