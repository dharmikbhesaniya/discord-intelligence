package app.attention.profile;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Table {@code guild_topic}. Every query is a constant; values are bound parameters. */
interface GuildTopicRepository extends JpaRepository<GuildTopicEntity, GuildTopicEntity.Key> {

	List<GuildTopicEntity> findByGuildIdOrderByCreatedAtAscTopicIdAsc(long guildId);

	/** Add a topic, or replace the words of an existing one. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			insert into guild_topic (guild_id, topic_id, terms, created_by) values (:guildId, :topicId, :terms, :actorId)
			on conflict (guild_id, topic_id) do update set terms = excluded.terms""")
	void upsert(@Param("guildId") long guildId, @Param("topicId") String topicId, @Param("terms") String[] terms,
			@Param("actorId") long actorId);

	/** @return rows deleted (0 or 1) */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from GuildTopicEntity t where t.guildId = :guildId and t.topicId = :topicId")
	int deleteTopic(@Param("guildId") long guildId, @Param("topicId") String topicId);
}
