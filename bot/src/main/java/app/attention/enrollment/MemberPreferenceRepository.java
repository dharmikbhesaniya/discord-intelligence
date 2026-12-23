package app.attention.enrollment;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code member_preference}. Every query is a constant; values are bound parameters. */
interface MemberPreferenceRepository extends JpaRepository<MemberPreferenceEntity, Long> {

	@Query("select p.userId from MemberPreferenceEntity p where p.combineDigests = true")
	List<Long> combiningDigestUserIds();

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into member_preference (user_id, combine_digests) values (:userId, :combine)
			on conflict (user_id) do update set combine_digests = excluded.combine_digests, updated_at = now()""")
	void upsertCombineDigests(@Param("userId") long userId, @Param("combine") boolean combine);

	/** V-PRIV-03: drop the member's preferences once they have no server left. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			delete from MemberPreferenceEntity p where p.userId = :userId
			and not exists (select e from MemberEnrollmentEntity e where e.userId = :userId)""")
	void deleteIfNoServerLeft(@Param("userId") long userId);
}
