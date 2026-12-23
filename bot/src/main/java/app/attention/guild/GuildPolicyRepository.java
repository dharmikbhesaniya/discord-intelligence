package app.attention.guild;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code guild_policy}. Every query is a constant; values are bound parameters. */
interface GuildPolicyRepository extends JpaRepository<GuildPolicyEntity, Long> {

	/** @return 1 if a default policy was created, 0 if the server already had one */
	@Modifying
	@Query(nativeQuery = true, value = "insert into guild_policy (guild_id) values (:guildId) on conflict do nothing")
	int insertDefault(@Param("guildId") long guildId);

	/** The policy of a server whose bot is installed (status ACTIVE). */
	@Query("select p from GuildPolicyEntity p, GuildEntity g where g.guildId = p.guildId and p.guildId = :guildId and g.status = 'ACTIVE'")
	Optional<GuildPolicyEntity> findActive(@Param("guildId") long guildId);

	/**
	 * V-CFG-04: optimistic lock. Raises the version only if it is still {@code expectedVersion}, in one statement, so two
	 * saves can't both pass.
	 *
	 * @return 1 if claimed, 0 if someone saved in between
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update GuildPolicyEntity p set p.version = p.version + 1, p.updatedBy = :actorId, p.updatedAt = CURRENT_TIMESTAMP
			where p.guildId = :guildId and p.version = :expectedVersion""")
	int claimVersion(@Param("guildId") long guildId, @Param("actorId") long actorId, @Param("expectedVersion") int expectedVersion);

	@Modifying
	@Query("update GuildPolicyEntity p set p.intelligenceEnabled = false where p.guildId = :guildId")
	void disableIntelligence(@Param("guildId") long guildId);
}
