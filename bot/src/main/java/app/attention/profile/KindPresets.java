package app.attention.profile;

import java.util.List;
import java.util.Optional;

/**
 * DEV-11: ready-made kinds of message a member can add in one click. Each becomes the member's own kind (P67): opt-in,
 * matched by its words (and by meaning when AI is on), and the member can untick or remove it. The 14 built-in kinds
 * are unchanged; nothing here reaches anyone who didn't add it.
 */
public final class KindPresets {

	public record Preset(String key, String name, List<String> words) {
	}

	public static final List<Preset> ALL = List.of(
			new Preset("jobs", "Job postings", List.of("we're hiring", "we are hiring", "job opening", "open role", "open position", "vacancy",
					"engineer opening", "developer opening", "designer opening", "job post", "now hiring", "apply now")),
			new Preset("internships", "Internships", List.of("internship", "internships", "intern position", "interns wanted", "summer intern")),
			new Preset("scholarships", "Scholarships & grants", List.of("scholarship", "scholarships", "grant", "grants", "fellowship", "bursary",
					"stipend")),
			new Preset("opportunities", "Calls & opportunities", List.of("call for proposals", "call for papers", "cfp", "applications open",
					"applications are open", "accepting applications", "call for speakers")),
			new Preset("hackathons", "Hackathons & contests", List.of("hackathon", "hackathons", "game jam", "competition", "contest")),
			new Preset("offers", "Offers & discounts", List.of("discount", "promo code", "coupon", "free trial", "offer expires", "sale ends")),
			new Preset("maintenance", "Maintenance notices", List.of("scheduled maintenance", "maintenance window", "planned maintenance",
					"planned downtime", "maintenance notice")),
			new Preset("status", "Status updates", List.of("status update", "status page", "incident update", "progress update")),
			new Preset("meeting-changes", "Meeting changes", List.of("meeting moved", "meeting rescheduled", "meeting cancelled", "meeting canceled",
					"call cancelled", "call canceled", "rescheduled", "new time")),
			new Preset("resolved", "Incident resolved", List.of("all clear", "back to normal", "incident resolved", "postmortem", "post-mortem",
					"root cause")),
			new Preset("moderation", "Moderation & safety", List.of("spam", "scam", "raid", "harassment", "phishing link", "report a user",
					"banned")),
			new Preset("reviews", "PR review requests", List.of("review my pr", "pr review", "pull request", "please review", "code review",
					"needs review")));

	private KindPresets() {
	}

	public static Optional<Preset> find(String key) {
		return ALL.stream().filter(p -> p.key().equals(key)).findFirst();
	}
}
