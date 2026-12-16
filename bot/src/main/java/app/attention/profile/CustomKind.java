package app.attention.profile;

import java.util.List;
import java.util.UUID;

/**
 * A member's own kind of message (P67), defined by the words that mean it, e.g. "Customer complaints" = refund,
 * chargeback, angry customer. While {@code following}, a message containing one of the words counts like a built-in
 * kind the member follows: relevant to them, and the usual urgency rules pick DM, digest or inbox.
 */
public record CustomKind(UUID id, String name, List<String> phrases, boolean following) {

	public static final int MAX_PER_MEMBER = 10;
	public static final int MAX_NAME = 40;
	public static final int MAX_PHRASES = 20;

	public CustomKind {
		phrases = List.copyOf(phrases);
	}
}
