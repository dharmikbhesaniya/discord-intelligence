package app.attention.profile;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code attention_rule}. Every query is a constant; values are bound parameters. */
interface AttentionRuleRepository extends JpaRepository<AttentionRuleEntity, UUID> {

	/** One enabled rule as profile loading reads it, with "snoozed now" and "ended" judged by the database clock. */
	interface RuleRow {
		Long getUserId();

		String getKind();

		String getAction();

		String getCondition();

		UUID getRuleId();

		boolean isSnoozed();

		boolean isExpired();
	}

	@Query("""
			select r.userId as userId, r.kind as kind, r.action as action, r.condition as condition, r.ruleId as ruleId,
			       case when r.snoozedUntil > CURRENT_TIMESTAMP then true else false end as snoozed,
			       case when r.expiresAt <= CURRENT_TIMESTAMP then true else false end as expired
			from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId in :userIds and r.enabled = true order by r.createdAt, r.ruleId""")
	List<RuleRow> enabledRules(@Param("guildId") long guildId, @Param("userIds") Collection<Long> userIds);

	long countByGuildIdAndUserIdAndKind(long guildId, long userId, String kind);

	@Query("""
			select count(r) from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId = :userId and r.kind = 'TEMPORARY' and r.expiresAt > CURRENT_TIMESTAMP""")
	long countActiveTemporary(@Param("guildId") long guildId, @Param("userId") long userId);

	/** The member's rules and kinds that are snoozed now, soonest end first. */
	@Query("""
			select r from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId = :userId and r.snoozedUntil > CURRENT_TIMESTAMP order by r.snoozedUntil""")
	List<AttentionRuleEntity> snoozed(@Param("guildId") long guildId, @Param("userId") long userId);

	/** The member's temporary interests that haven't ended, soonest end first. */
	@Query("""
			select r from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId = :userId and r.kind = 'TEMPORARY' and r.expiresAt > CURRENT_TIMESTAMP
			order by r.expiresAt""")
	List<AttentionRuleEntity> activeTemporary(@Param("guildId") long guildId, @Param("userId") long userId);

	/**
	 * Native: the end is computed by the database clock ({@code make_interval}), like every other "now" check on this table.
	 * The id is chosen by the caller.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into attention_rule (rule_id, guild_id, user_id, kind, condition, action, expires_at)
			values (:ruleId, :guildId, :userId, 'TEMPORARY', cast(:condition as jsonb), 'BOOST', now() + make_interval(days => :days))""")
	void insertTemporary(@Param("ruleId") UUID ruleId, @Param("guildId") long guildId, @Param("userId") long userId,
			@Param("condition") String condition, @Param("days") int days);

	/** @return rows deleted (0 or 1) */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			delete from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId = :userId and r.kind = :kind and r.ruleId = :ruleId""")
	int deleteOwn(@Param("guildId") long guildId, @Param("userId") long userId, @Param("kind") String kind, @Param("ruleId") UUID ruleId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			delete from AttentionRuleEntity r
			where r.guildId = :guildId and r.userId = :userId and r.kind = :kind and r.action = :action""")
	void deleteList(@Param("guildId") long guildId, @Param("userId") long userId, @Param("kind") String kind, @Param("action") String action);

	/** @return rows deleted */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AttentionRuleEntity r where r.guildId = :guildId and r.userId = :userId")
	int deleteMember(@Param("guildId") long guildId, @Param("userId") long userId);

	/** Temporary interests that ended. Called by a scheduled job outside any service transaction, so it runs in its own. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AttentionRuleEntity r where r.kind = 'TEMPORARY' and r.expiresAt <= CURRENT_TIMESTAMP")
	void deleteEndedTemporary();

	/** @param until null = not snoozed. @return 1 if it is one of the member's rules or kinds, else 0 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update AttentionRuleEntity r set r.snoozedUntil = :until, r.updatedAt = CURRENT_TIMESTAMP
			where r.guildId = :guildId and r.userId = :userId and r.ruleId = :ruleId and r.kind in ('COMPOSITE', 'CUSTOM_KIND')""")
	int setSnoozedUntil(@Param("guildId") long guildId, @Param("userId") long userId, @Param("ruleId") UUID ruleId,
			@Param("until") Instant until);

	/** Native: sets one key inside the jsonb condition. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update attention_rule set condition = jsonb_set(condition, '{following}', to_jsonb(cast(:following as boolean))), updated_at = now()
			where guild_id = :guildId and user_id = :userId and kind = 'CUSTOM_KIND' and rule_id = :kindId""")
	void setFollowing(@Param("guildId") long guildId, @Param("userId") long userId, @Param("kindId") UUID kindId,
			@Param("following") boolean following);

	/** Native: takes a removed server topic out of every member's topic lists and custom rules (jsonb operators). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			update attention_rule set condition = jsonb_set(condition, '{topics}',
			    (select coalesce(jsonb_agg(t), cast('[]' as jsonb)) from jsonb_array_elements(condition->'topics') t
			     where t <> to_jsonb(cast(:topic as text)))),
			    updated_at = now()
			where guild_id = :guildId and kind in ('TOPIC', 'COMPOSITE') and condition->'topics' @> jsonb_build_array(cast(:topic as text))""")
	void removeTopic(@Param("guildId") long guildId, @Param("topic") String topic);
}
