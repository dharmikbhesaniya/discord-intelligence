package app.attention.enrollment;

/** Published after a member opts in, pauses, resumes, leaves or is forgotten. */
public record EnrollmentChanged(long guildId, long userId, Enrollment.Status status) {

	/** Status after the change; null when the member's data was deleted (/attention forget). */
	public boolean active() {
		return status == Enrollment.Status.OPTED_IN;
	}
}
