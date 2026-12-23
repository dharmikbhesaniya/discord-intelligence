package app.attention.profile;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Table {@code guild_topic} (P63): a topic a server's admins added, with the words that match it. */
@Entity
@Table(name = "guild_topic")
@IdClass(GuildTopicEntity.Key.class)
class GuildTopicEntity {

	record Key(Long guildId, String topicId) implements Serializable {
		Key() {
			this(null, null);
		}
	}

	@Id
	@Column(name = "guild_id")
	private Long guildId;

	@Id
	@Column(name = "topic_id")
	private String topicId;

	/** text[] */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "terms", nullable = false)
	private String[] terms;

	@Column(name = "created_by", nullable = false)
	private Long createdBy;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	protected GuildTopicEntity() {
	}

	String getTopicId() {
		return topicId;
	}

	List<String> getTerms() {
		return List.of(terms);
	}
}
