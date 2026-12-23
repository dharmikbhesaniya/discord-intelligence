package app.attention.inbox;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code feedback}. Every query is a constant; values are bound parameters. */
interface FeedbackRepository extends JpaRepository<FeedbackEntity, UUID> {

	/** One aggregate row: how many feedback rows have this verdict and reason (no member ids, no content). */
	interface VerdictCount {
		String getVerdict();

		String getReason();

		long getTotal();
	}

	@Query("select f.verdict as verdict, f.reason as reason, count(f) as total from FeedbackEntity f where f.guildId = :guildId group by f.verdict, f.reason")
	List<VerdictCount> countsByVerdictAndReason(@Param("guildId") long guildId);

	/** The undo data of the suggestion applied for this decision, if it is still undoable. */
	@Query("""
			select f.undo from FeedbackEntity f
			where f.decisionId = :decisionId and f.userId = :userId and f.suggestionApplied = true and f.undo is not null""")
	Optional<String> appliedUndo(@Param("decisionId") UUID decisionId, @Param("userId") long userId);

	/** V-FB-02: one verdict per decision; a new one replaces it. */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			insert into feedback (decision_id, guild_id, user_id, verdict, reason) values (:decisionId, :guildId, :userId, :verdict, cast(:reason as text))
			on conflict (decision_id) do update set verdict = excluded.verdict, reason = excluded.reason, updated_at = now()""")
	void upsert(@Param("decisionId") UUID decisionId, @Param("guildId") long guildId, @Param("userId") long userId,
			@Param("verdict") String verdict, @Param("reason") String reason);

	/** Stores the applied suggestion's reverse (JSON text, cast to jsonb in the database). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update feedback set suggestion_applied = true, undo = cast(:undo as jsonb), updated_at = now() where decision_id = :decisionId""")
	void markApplied(@Param("decisionId") UUID decisionId, @Param("undo") String undo);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update FeedbackEntity f set f.suggestionApplied = false, f.undo = null, f.updatedAt = CURRENT_TIMESTAMP where f.decisionId = :decisionId")
	void clearApplied(@Param("decisionId") UUID decisionId);
}
