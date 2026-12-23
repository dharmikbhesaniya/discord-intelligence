package app.attention.enrollment;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** DEV-25: a member's choices across all their servers (for now: one combined daily digest instead of one per server). */
@Service
public class MemberPreferences {

	private final MemberPreferenceRepository repo;

	MemberPreferences(MemberPreferenceRepository repo) {
		this.repo = repo;
	}

	/** Off unless the member turned it on. */
	public boolean combineDigests(long userId) {
		return repo.findById(userId).map(MemberPreferenceEntity::isCombineDigests).orElse(false);
	}

	/** Members who chose one combined digest. */
	public java.util.Set<Long> combiningDigests() {
		return new java.util.HashSet<>(repo.combiningDigestUserIds());
	}

	@Transactional
	public void setCombineDigests(long userId, boolean combine) {
		repo.upsertCombineDigests(userId, combine);
	}

	/** V-PRIV-03: after /attention forget in their last server, nothing about the member stays. */
	@EventListener
	void on(EnrollmentChanged e) {
		if (e.status() == null) {
			repo.deleteIfNoServerLeft(e.userId());
		}
	}
}
