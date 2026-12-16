package app.attention.rules;

import java.util.Map;

import app.attention.discordadapter.UserError;
import app.attention.profile.CustomRule;
import app.attention.profile.TopicCatalog;
import org.springframework.stereotype.Service;

/** Public entry point for turning a plain-language alert description into an editable draft {@link CustomRule}. */
@Service
public class RuleDraftService {

	private final RuleProposer proposer;

	RuleDraftService(TopicCatalog topics) {
		this.proposer = new RuleProposer(topics);
	}

	/**
	 * Drafts a rule from plain-language text. Callers pass only channels the member can see.
	 */
	public CustomRule proposeFromDescription(long guildId, String description, Map<String, Long> visibleChannelsByName) {
		if (description == null || description.isBlank() || description.strip().length() < 5) {
			throw new UserError("Describe what you want to be alerted about (at least 5 characters).");
		}
		CustomRule draft = proposer.fromDescription(guildId, description, visibleChannelsByName);
		try {
			draft.validate();
		}
		catch (UserError e) {
			throw new UserError("I couldn't find anything to match in that. Put the exact words in quotes, e.g. "
					+ "alert me when someone says \"build failed\" in #qa, or build the rule manually.");
		}
		return draft;
	}
}
