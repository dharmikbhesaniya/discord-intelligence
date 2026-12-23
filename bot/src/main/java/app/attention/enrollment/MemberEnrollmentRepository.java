package app.attention.enrollment;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code member_enrollment}. Every query is a constant; values are bound parameters. */
interface MemberEnrollmentRepository extends JpaRepository<MemberEnrollmentEntity, MemberEnrollmentEntity.Key> {

	/** Opt in, or opt in again with new consent and delivery mode (DMs are tried again). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into member_enrollment (guild_id, user_id, status, consent_version, delivery_mode)
			values (:guildId, :userId, 'OPTED_IN', :consentVersion, :deliveryMode)
			on conflict (guild_id, user_id) do update set status = 'OPTED_IN', consent_version = excluded.consent_version,
			    delivery_mode = excluded.delivery_mode, dm_available = true, updated_at = now()""")
	void upsertOptedIn(@Param("guildId") long guildId, @Param("userId") long userId, @Param("consentVersion") int consentVersion,
			@Param("deliveryMode") String deliveryMode);

	List<MemberEnrollmentEntity> findByUserIdOrderByGuildId(long userId);

	/** Opted-in members in active servers who get digests (not QUIET). Native: joins the guild module's table. */
	@Query(nativeQuery = true, value = """
			select e.* from member_enrollment e join guild g using (guild_id)
			where e.status = 'OPTED_IN' and e.delivery_mode <> 'QUIET' and g.status = 'ACTIVE'""")
	List<MemberEnrollmentEntity> digestCandidates();

	@Query("select e.userId from MemberEnrollmentEntity e where e.guildId = :guildId and e.status = 'OPTED_IN'")
	List<Long> optedInUserIds(@Param("guildId") long guildId);

	@Query("select e.userId from MemberEnrollmentEntity e where e.guildId = :guildId and e.ageRestrictedOptIn = true")
	List<Long> ageRestrictedOptInUserIds(@Param("guildId") long guildId);

	long countByGuildIdAndStatus(long guildId, String status);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.status = :status, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setStatus(@Param("guildId") long guildId, @Param("userId") long userId, @Param("status") String status);

	/** @return 1 if the member was marked as left, 0 if unknown or already left */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.status = 'LEFT', e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId and e.status <> 'LEFT'""")
	int markLeft(@Param("guildId") long guildId, @Param("userId") long userId);

	/** P70: try DMs again (leaves updated_at as it is). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update MemberEnrollmentEntity e set e.dmAvailable = true where e.guildId = :guildId and e.userId = :userId")
	void markDmAvailable(@Param("guildId") long guildId, @Param("userId") long userId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.dmAvailable = false, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void markDmUnavailable(@Param("guildId") long guildId, @Param("userId") long userId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.deliveryMode = :mode, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setDeliveryMode(@Param("guildId") long guildId, @Param("userId") long userId, @Param("mode") String mode);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.digestTime = :digestTime, e.quietStart = :quietStart, e.quietEnd = :quietEnd,
			    e.timezone = :timezone, e.maxImmediatePerHour = :hourlyCap, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setSchedule(@Param("guildId") long guildId, @Param("userId") long userId, @Param("digestTime") LocalTime digestTime,
			@Param("quietStart") LocalTime quietStart, @Param("quietEnd") LocalTime quietEnd, @Param("timezone") String timezone,
			@Param("hourlyCap") int hourlyCap);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.skipNativePings = :skip, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setSkipNativePings(@Param("guildId") long guildId, @Param("userId") long userId, @Param("skip") boolean skip);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.ageRestrictedOptIn = :optIn, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setAgeRestrictedOptIn(@Param("guildId") long guildId, @Param("userId") long userId, @Param("optIn") boolean optIn);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberEnrollmentEntity e set e.maxImmediatePerHour = :cap, e.updatedAt = CURRENT_TIMESTAMP
			where e.guildId = :guildId and e.userId = :userId""")
	void setHourlyCap(@Param("guildId") long guildId, @Param("userId") long userId, @Param("cap") int cap);

	/** Called outside a service transaction (the digest job), so it runs in its own. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update MemberEnrollmentEntity e set e.lastDigestOn = :day where e.guildId = :guildId and e.userId = :userId")
	void setLastDigestOn(@Param("guildId") long guildId, @Param("userId") long userId, @Param("day") LocalDate day);

	/** @return rows deleted (0 or 1) */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from MemberEnrollmentEntity e where e.guildId = :guildId and e.userId = :userId")
	int deleteMember(@Param("guildId") long guildId, @Param("userId") long userId);
}
