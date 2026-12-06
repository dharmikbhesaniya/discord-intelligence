package app.attention.delivery;

import app.attention.discordadapter.CustomId;
import app.attention.events.ComponentSigner;

/** Custom ids for buttons on notification DMs: {@code fb:<action>:<decisionId>:<signature>} (≤ 100 chars). */
public final class FeedbackIds {

	public static final String PREFIX = "fb";

	private FeedbackIds() {
	}

	public static String of(String action, String decisionId, long userId, ComponentSigner signer) {
		return CustomId.of(PREFIX, action, decisionId, signer.sign(action, decisionId, userId));
	}
}
