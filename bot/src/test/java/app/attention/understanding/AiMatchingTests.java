package app.attention.understanding;

import static app.attention.TestData.count;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import app.attention.events.IncomingMessage;
import app.attention.profile.CustomRule;
import app.attention.rules.RuleDraftService;
import org.junit.jupiter.api.Test;

/**
 * P68, P69: Jev makes the judgment calls (second opinion, matching by meaning, close calls); the writer (Claude or
 * ChatGPT) writes rule drafts and summaries; the rules stay in charge. Both are scripted; nothing leaves the machine.
 */

/** AI help: consent, the second opinion, matching by meaning, and describing a rule in words. */
class AiMatchingTests extends AiTestSupport {

	// --- consent -------------------------------------------------------------------------------------------------

	@Test
	void nothingIsSentToAnyModelUntilTheAdminAllowsAi_V_AI_01() {
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.99);
		post("general", COMPLAINT);
		post("incidents", LONG_OUTAGE);
		dispatcher.dispatchOnce();
		assertThat(ruleDrafts.draft(g.guildId, "tell me when \"deploy failed\"", Map.of()).byAi()).isFalse();
		assertThat(understanding.understand(g.guildId, UNCLEAR, false).source()).isEqualTo("rules");
		assertThat(writer.asks).isEmpty();
		assertThat(jev.calls).hasValue(0);
		assertThat(count(jdbc, "select count(*) from decision where model_version <> 'rules'")).isZero();
	}

	// --- second opinion --------------------------------------------------------------------------------------------

	@Test
	void jevGivesTheSecondOpinionWhenRulesAreUnsure() {
		allowAi();
		assertThat(understanding.understand(g.guildId, "Production Redis is down, checkout API returning 500 errors for everyone", false)
				.source()).as("rules were sure").isEqualTo("rules");
		assertThat(jev.calls).as("no interests, rules sure: nothing to ask").hasValue(0);
		EventSignals s = understanding.understand(g.guildId, UNCLEAR, false);
		assertThat(s.source()).isEqualTo("model:jev-1.14.0");
		assertThat(s.eventType()).isEqualTo("INCIDENT");
		assertThat(jev.understandRequests.getFirst().allowedEventTypes()).contains("INCIDENT", "OTHER");
		assertThat(writer.asks).as("the writer never decides").isEmpty();
	}

	// --- matching by meaning -------------------------------------------------------------------------------------

	@Test
	void aMessageAboutAKindAMemberFollowsReachesThemWithoutItsWords() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.92);
		long msg = post("general", COMPLAINT);
		assertThat(reasons(msg, designer)).contains("MEANING:Customer complaints");
		assertThat(outcome(msg, designer)).as("a meaning match alone never interrupts").isNotEqualTo("IMMEDIATE");
		var asked = jev.understandRequests.getFirst();
		assertThat(asked.interests()).anySatisfy(q -> {
			assertThat(q.label()).isEqualTo("Customer complaints");
			assertThat(q.hints()).containsExactly("complaint");
		});
		assertThat(asked.toString()).as("never who follows what").doesNotContain(String.valueOf(designer));
	}

	@Test
	void aDecisionJevMatchedByMeaningIsNotCalledRuleBasedOnly() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.92);
		long msg = post("general", "Production Redis is down, checkout API returning 500 errors for everyone");
		assertThat(jev.understandRequests.getFirst().allowedEventTypes()).as("the rules were sure").isEmpty();
		assertThat(reasons(msg, designer)).contains("MEANING:Customer complaints");
		assertThat(modelVersion(msg, designer)).isEqualTo("rules+jev");
	}

	@Test
	void unsureMeaningMatchesAreIgnored() {
		allowAi();
		long designer = g.member("p-designer");
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.79);
		long msg = post("general", COMPLAINT);
		assertThat(reasons(msg, designer)).isNull();
	}

	@Test
	void meaningMatchesCannotReachMembersWhoCantOpenTheChannel_V_AUTH() {
		allowAi();
		long designer = g.member("p-designer");
		assertThat(g.canView(designer, g.channel("backend"))).as("fixture").isFalse();
		profiles.addCustomKind(g.guildId, designer, "Customer complaints", "complaint");
		jev.interestYes.put("Customer complaints", 0.95);
		long msg = post("backend", COMPLAINT);
		assertThat(reasons(msg, designer)).isNull();
	}

	@Test
	void oneJevCallPerMessageCarriesTheSecondOpinionAndTheInterests() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		post("general", "the checkout thing is acting weird again, customers keep writing in about it");
		assertThat(jev.calls).hasValue(1);
		var asked = jev.understandRequests.getFirst();
		assertThat(asked.allowedEventTypes()).as("rules were unsure").isNotEmpty();
		assertThat(asked.interests()).isNotEmpty();
	}

	@Test
	void noJevCallForShortTextOrCaughtUpMessages() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Customer complaints", "complaint");
		post("general", "v2.3 is out");
		assertThat(jev.understandRequests).as("too short to match by meaning").allSatisfy(r -> assertThat(r.interests()).isEmpty());
		jev.reset();
		post("general", COMPLAINT, IncomingMessage.Origin.BACKFILL);
		assertThat(jev.calls).as("caught-up messages never reach a model").hasValue(0);
	}

	@Test
	void labelsSentToJevAreRedacted_V_AI_02() {
		allowAi();
		profiles.addCustomKind(g.guildId, g.member("p-designer"), "Mail from boss@example.com", "escalation");
		post("general", COMPLAINT);
		assertThat(jev.understandRequests.getFirst().interests().toString()).contains("[email]").doesNotContain("boss@example.com");
	}


	// --- describe in words -----------------------------------------------------------------------------------------

	@Test
	void ruleDraftsByAiKeepOnlyWhatTheMemberCanChoose() {
		allowAi();
		writer.answers.put("rule_draft", a -> """
				{"understood":true,"name":"Payment failures","phrases":["Payment failed","payment  failed","charge declined"],
				 "all_phrases":false,"topics":["customer","not-a-topic"],"event_types":["INCIDENT","BOGUS"],
				 "channels":["backend","hr-private"],"action":"NOTIFY"}""");
		long backend = g.channel("backend");
		RuleDraftService.Draft d = ruleDrafts.draft(g.guildId, "ping me right away when payments fail in <#" + backend + ">",
				Map.of("backend", backend));
		assertThat(d.byAi()).isTrue();
		CustomRule r = d.rule();
		assertThat(r.phrases()).containsExactly("payment failed", "charge declined");
		assertThat(r.topics()).containsExactly("customer");
		assertThat(r.eventTypes()).containsExactly("INCIDENT");
		assertThat(r.channels()).as("only channels the member can see").containsExactly(backend);
		assertThat(r.action()).isEqualTo(CustomRule.Action.NOTIFY);
		var ask = writer.asks("rule_draft").getFirst();
		assertThat(ask.user()).contains("#backend").doesNotContain(String.valueOf(backend));
		assertThat(ask.system()).contains("- backend").doesNotContain("hr-private");
	}

	@Test
	void ruleDraftsFallBackToTheRulesWhenAiFailsOrIsUnsure() {
		allowAi();
		RuleDraftService.Draft unsure = ruleDrafts.draft(g.guildId, "tell me when someone says \"deploy failed\"", Map.of());
		assertThat(unsure.byAi()).isFalse();
		assertThat(unsure.rule().phrases()).containsExactly("deploy failed");
		writer.fail = true;
		RuleDraftService.Draft failed = ruleDrafts.draft(g.guildId, "tell me when someone says \"deploy failed\"", Map.of());
		assertThat(failed.byAi()).isFalse();
		assertThat(failed.rule().phrases()).containsExactly("deploy failed");
	}
}
