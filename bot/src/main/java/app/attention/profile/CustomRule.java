package app.attention.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import app.attention.discordadapter.UserError;

/**
 * A member's own alert criterion (P62, blueprint V-RULE-06 composite rules): every part that is set must match.
 * Example: phrases ["deploy failed", "build failed"] (any) · event type RELEASE · channel #qa-alerts → notify now.
 *
 * @param phrases    whole-word phrases; any one (or all, if {@code allPhrases}) must appear
 * @param topics     at least one of these topics must appear (empty = any)
 * @param eventTypes the message must be one of these kinds (empty = any)
 * @param channels   the message must be in one of these channels (threads count as their parent; empty = anywhere)
 */
public record CustomRule(UUID id, String name, List<String> phrases, boolean allPhrases, Set<String> topics, Set<String> eventTypes,
		Set<Long> channels, Action action) {

	public static final int MAX_PER_MEMBER = 20;
	public static final int MAX_PHRASES = 10;
	public static final int MAX_NAME = 60;

	public enum Action {
		/** Push right away (like an always-notify keyword). */
		NOTIFY("notify me right away", "ALWAYS"),
		/** Counts as strongly relevant; the usual urgency rules decide between DM, digest and inbox. */
		IMPORTANT("treat as important", "BOOST"),
		/** DEV-28: its matches wait for the digest; never a DM by itself (a critical alert or a notify setting still is). */
		DIGEST("only in my digest", "DIGEST"),
		/** Never notify (like a muted topic). */
		NEVER("never notify me", "NEVER");

		public final String label;
		public final String storedAs;

		Action(String label, String storedAs) {
			this.label = label;
			this.storedAs = storedAs;
		}

		public static Action fromStored(String s) {
			for (Action a : values()) {
				if (a.storedAs.equals(s)) {
					return a;
				}
			}
			throw new IllegalArgumentException(s);
		}
	}

	public CustomRule {
		phrases = List.copyOf(phrases);
		topics = Set.copyOf(topics);
		eventTypes = Set.copyOf(eventTypes);
		channels = Set.copyOf(channels);
	}

	/** V-RULE-06: a rule needs at least one condition, bounded sizes and known kinds of messages. */
	public void validate() {
		if (phrases.isEmpty() && topics.isEmpty() && eventTypes.isEmpty() && channels.isEmpty()) {
			throw new UserError("A rule needs at least one condition: words, a topic, a kind of message or a channel.");
		}
		if (phrases.size() > MAX_PHRASES) {
			throw new UserError("A rule can have at most " + MAX_PHRASES + " phrases.");
		}
		for (String t : eventTypes) {
			if (!EventTypes.LABELS.containsKey(t)) {
				throw new UserError("Unknown kind of message: " + t);
			}
		}
		if (name == null || name.isBlank() || name.length() > MAX_NAME) {
			throw new UserError("A rule name must be 1–" + MAX_NAME + " characters.");
		}
	}

	/** One line a member can read: "“deploy failed” or “build failed” · Releases & deploys · in <#1> → notify me right away". */
	public String describe() {
		List<String> parts = new ArrayList<>();
		if (!phrases.isEmpty()) {
			parts.add(String.join(allPhrases ? " and " : " or ", phrases.stream().map(p -> "“" + p + "”").toList()));
		}
		if (!topics.isEmpty()) {
			parts.add("topic " + String.join("/", topics.stream().sorted().toList()));
		}
		if (!eventTypes.isEmpty()) {
			parts.add(String.join(" or ", eventTypes.stream().sorted().map(EventTypes.LABELS::get).toList()));
		}
		if (!channels.isEmpty()) {
			parts.add("in " + String.join(" ", channels.stream().sorted().map(c -> "<#" + c + ">").toList()));
		}
		return String.join(" · ", parts) + " → " + action.label;
	}
}
