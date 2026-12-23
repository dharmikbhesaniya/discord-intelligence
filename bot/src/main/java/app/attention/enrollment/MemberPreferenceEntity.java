package app.attention.enrollment;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code member_preference} (DEV-25): a member's choices that span all their servers. */
@Entity
@Table(name = "member_preference")
class MemberPreferenceEntity {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Column(name = "combine_digests", nullable = false)
	private boolean combineDigests;

	@Column(name = "updated_at", insertable = false, updatable = false)
	private Instant updatedAt;

	protected MemberPreferenceEntity() {
	}

	boolean isCombineDigests() {
		return combineDigests;
	}
}
