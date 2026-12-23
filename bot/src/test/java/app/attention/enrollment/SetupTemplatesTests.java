package app.attention.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import app.attention.discordadapter.CustomId;
import app.attention.profile.EventTypes;
import app.attention.profile.TopicCatalog;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** DEV-31: guided setup templates. They only pre-fill the setup form; the member edits and confirms; nothing is inferred. */
class SetupTemplatesTests {

	@Test
	void fiveTemplatesUseOnlyRealTopicsKindsAndModes_DEV31() throws Exception {
		var lexicon = JsonMapper.builder().build().readTree(Files.readString(Path.of("contracts/lexicon/topics.json"))).get("topics");
		assertThat(SetupTemplates.ALL).extracting(SetupTemplates.Template::id)
				.containsExactly("developer", "designer", "moderator", "founder", "student");
		for (SetupTemplates.Template t : SetupTemplates.ALL) {
			assertThat(t.topics()).as(t.id()).isNotEmpty().hasSizeLessThanOrEqualTo(10).allMatch(lexicon::has);
			assertThat(t.eventTypes()).as(t.id()).allMatch(EventTypes.LABELS::containsKey);
			assertThat(t.description()).as(t.id()).isNotBlank();
		}
		assertThat(SetupTemplates.find("student")).map(SetupTemplates.Template::mode).contains(Enrollment.DeliveryMode.DIGEST_ONLY);
		assertThat(SetupTemplates.find("nobody")).isEmpty();
	}

	@Test
	void setupOffersTemplatesAndShowsADraftsChoices_DEV31() {
		List<String> options = List.of("api", "backend", "ci", "deploy", "redis", "design", "ui");
		var empty = AttentionCommands.setupRows(options, null);
		assertThat(empty).hasSize(5);
		StringSelectMenu templates = (StringSelectMenu) empty.getFirst().getComponents().getFirst();
		assertThat(templates.getCustomId()).isEqualTo("attn:setup-template");
		assertThat(templates.getOptions()).extracting(o -> o.getValue()).containsExactly("developer", "designer", "moderator", "founder", "student");

		var dev = SetupTemplates.find("developer").orElseThrow();
		var rows = AttentionCommands.setupRows(options, new SetupDrafts.Draft(Set.copyOf(dev.topics()), Set.copyOf(dev.eventTypes()), dev.mode(),
				java.time.Instant.now()));
		StringSelectMenu topics = (StringSelectMenu) rows.get(1).getComponents().getFirst();
		assertThat(topics.getOptions().stream().filter(o -> o.isDefault()).map(o -> o.getValue()))
				.as("the template's topics are pre-selected, still editable").contains("api", "deploy", "redis");
	}

	/** Choosing a template only fills the draft and the menus: nobody is opted in until they press Save. */
	@Test
	void choosingATemplateNeverOptsAnyoneIn_DEV31() {
		EnrollmentService enrollments = mock(EnrollmentService.class);
		TopicCatalog topics = mock(TopicCatalog.class);
		when(topics.serverTopics(anyLong())).thenReturn(java.util.Map.of());
		when(topics.defaultIds()).thenReturn(List.of("api", "deploy", "redis", "ci"));
		SetupDrafts drafts = new SetupDrafts();
		var commands = new AttentionCommands(enrollments, null, topics, drafts);
		StringSelectInteractionEvent event = mock(StringSelectInteractionEvent.class, RETURNS_DEEP_STUBS);
		when(event.getGuild().getIdLong()).thenReturn(1L);
		when(event.getUser().getIdLong()).thenReturn(2L);
		when(event.getValues()).thenReturn(List.of("developer"));
		commands.onStringSelect(event, CustomId.parse("attn:setup-template"));
		verifyNoInteractions(enrollments);
		assertThat(drafts.update(new SetupDrafts.Key(1, 2), null, null, null).topics()).contains("api", "deploy", "redis");
	}
}
