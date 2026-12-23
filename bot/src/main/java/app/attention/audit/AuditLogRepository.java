package app.attention.audit;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code audit_log}. Every query is a constant; values are bound parameters. */
interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {

	@Query("select a from AuditLogEntity a where a.guildId = :guildId order by a.at desc, a.id desc")
	List<AuditLogEntity> recent(@Param("guildId") long guildId, Pageable page);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AuditLogEntity a where a.guildId = :guildId")
	void deleteForGuild(@Param("guildId") long guildId);
}
