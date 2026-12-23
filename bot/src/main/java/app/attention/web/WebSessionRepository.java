package app.attention.web;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code web_session}. Every query is a constant; values are bound parameters. */
interface WebSessionRepository extends JpaRepository<WebSessionEntity, byte[]> {

	/** The session with this token hash, unless it has expired. */
	@Query("select w from WebSessionEntity w where w.tokenHash = :tokenHash and w.expiresAt > CURRENT_TIMESTAMP")
	Optional<WebSessionEntity> findLive(@Param("tokenHash") byte[] tokenHash);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from WebSessionEntity w where w.tokenHash = :tokenHash")
	void deleteByHash(@Param("tokenHash") byte[] tokenHash);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from WebSessionEntity w where w.expiresAt <= CURRENT_TIMESTAMP")
	void deleteExpired();
}
