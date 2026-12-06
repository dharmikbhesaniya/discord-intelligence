package app.attention.candidates;

import java.util.List;

/**
 * A member who might need to know about a message, with the explicit reasons (e.g. TOPIC:redis).
 * Eligibility (opted in, can view) is already checked.
 */
public record Candidate(long userId, List<Match> matches) {

	public record Match(Reason reason, String detail) {

		@Override
		public String toString() {
			return detail == null ? reason.name() : reason.name() + ":" + detail;
		}
	}

	public double strength() {
		return matches.stream().mapToDouble(m -> m.reason().strength).max().orElse(0);
	}

	public boolean has(Reason r) {
		return matches.stream().anyMatch(m -> m.reason() == r);
	}
}
