package app.attention.enrollment;

import java.util.List;
import java.util.Optional;

/**
 * DEV-31: guided starting points for /attention setup and the web onboarding. A template only pre-fills the setup form; the
 * member sees every choice, edits it, and confirms before anything is saved. Nothing is inferred from what they post.
 */
public final class SetupTemplates {

	/** @param topics built-in topic ids (bot/contracts/lexicon/topics.json); @param eventTypes kinds of message */
	public record Template(String id, String name, String description, List<String> topics, List<String> eventTypes,
			Enrollment.DeliveryMode mode) {
	}

	public static final List<Template> ALL = List.of(
			new Template("developer", "Developer", "Outages, deploys, CI and requests to you; DMs when it matters",
					List.of("api", "backend", "ci", "deploy", "kubernetes", "postgres", "redis", "monitoring", "security"),
					List.of("INCIDENT", "SECURITY_ALERT", "DIRECT_REQUEST", "DEADLINE", "RELEASE"), Enrollment.DeliveryMode.IMMEDIATE),
			new Template("designer", "Designer", "Design and UI work, reviews and deadlines; DMs only for important things",
					List.of("design", "ui", "frontend", "accessibility", "release"),
					List.of("DIRECT_REQUEST", "MEETING", "DEADLINE", "DECISION"), Enrollment.DeliveryMode.IMPORTANT_ONLY),
			new Template("moderator", "Moderator", "Spam, raids, security and community questions; DMs right away",
					List.of("moderation", "community", "security", "events"),
					List.of("SECURITY_ALERT", "DIRECT_REQUEST", "ANNOUNCEMENT", "QUESTION"), Enrollment.DeliveryMode.IMMEDIATE),
			new Template("founder", "Founder", "Roadmap, customers, hiring and launches; one daily digest except critical alerts",
					List.of("roadmap", "customer", "hiring", "release", "security"),
					List.of("DECISION", "DEADLINE", "INCIDENT", "MEETING"), Enrollment.DeliveryMode.DIGEST_ONLY),
			new Template("student", "Student", "Events, hackathons, deadlines and announcements; one daily digest",
					List.of("events", "hackathon", "community", "meeting"),
					List.of("EVENT", "DEADLINE", "ANNOUNCEMENT", "MEETING"), Enrollment.DeliveryMode.DIGEST_ONLY));

	private SetupTemplates() {
	}

	public static Optional<Template> find(String id) {
		return ALL.stream().filter(t -> t.id().equals(id)).findFirst();
	}
}
