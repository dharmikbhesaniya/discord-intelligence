package app.attention.web;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Table {@code web_session} (DEV-05): a signed-in browser session, keyed by the SHA-256 hash of its cookie token. */
@Entity
@Table(name = "web_session")
class WebSessionEntity {

	@Id
	@Column(name = "token_hash")
	private byte[] tokenHash;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "username", nullable = false)
	private String username;

	@Column(name = "avatar_url")
	private String avatarUrl;

	@Column(name = "dev_session", nullable = false)
	private boolean devSession;

	/** The member's servers from Discord OAuth, as JSON text stored as jsonb. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "oauth_guilds", nullable = false)
	private String oauthGuilds;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	protected WebSessionEntity() {
	}

	WebSessionEntity(byte[] tokenHash, long userId, String username, String avatarUrl, boolean devSession, String oauthGuilds,
			Instant expiresAt) {
		this.tokenHash = tokenHash;
		this.userId = userId;
		this.username = username;
		this.avatarUrl = avatarUrl;
		this.devSession = devSession;
		this.oauthGuilds = oauthGuilds;
		this.expiresAt = expiresAt;
	}

	Long getUserId() {
		return userId;
	}

	String getUsername() {
		return username;
	}

	String getAvatarUrl() {
		return avatarUrl;
	}

	boolean isDevSession() {
		return devSession;
	}

	String getOauthGuilds() {
		return oauthGuilds;
	}

	Instant getExpiresAt() {
		return expiresAt;
	}
}
