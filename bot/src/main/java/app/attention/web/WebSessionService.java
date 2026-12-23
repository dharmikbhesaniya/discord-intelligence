package app.attention.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import app.attention.events.ComponentSigner;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Web sessions (DEV-05): the {@code HttpOnly} cookie holds only a random token; the session lives in {@code web_session}
 * under the token's SHA-256 hash, so signing out or expiry ends it for every copy of the cookie. Also: signed OAuth state
 * and CSRF verification for state-changing API requests.
 */
@Service
class WebSessionService {

	static final String SESSION_COOKIE = "ATTN_SESSION";
	static final String OAUTH_STATE_COOKIE = "ATTN_OAUTH_STATE";
	static final String CSRF_HEADER = "X-Requested-With";
	static final String CSRF_VALUE = "AttentionWeb";
	/** Name shown when Discord gave none. */
	static final String DEFAULT_USERNAME = "Discord User";
	/** Random bytes in a session token and in an OAuth state. */
	static final int SESSION_TOKEN_BYTES = 32;
	static final int OAUTH_STATE_BYTES = 24;
	/** Longer cookie values are rejected without a database lookup. */
	static final int MAX_TOKEN_LENGTH = 100;
	static final Duration OAUTH_STATE_TTL = Duration.ofMinutes(10);

	record OAuthGuild(long guildId, String name, String iconUrl, boolean canManage) {
	}

	record WebSession(long userId, String username, String avatarUrl, boolean devSession, Instant expiresAt,
			List<OAuthGuild> oauthGuilds) {
	}

	private final ComponentSigner signer;
	private final WebProperties properties;
	private final WebSessionRepository sessions;
	private final JsonMapper json = JsonMapper.builder().build();
	private final SecureRandom random = new SecureRandom();

	WebSessionService(ComponentSigner signer, WebProperties properties, WebSessionRepository sessions) {
		this.signer = signer;
		this.properties = properties;
		this.sessions = sessions;
	}

	void createSession(HttpServletResponse response, long userId, String username, String avatarUrl,
			boolean devSession, List<OAuthGuild> oauthGuilds) {
		byte[] bytes = new byte[SESSION_TOKEN_BYTES];
		random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Duration ttl = Duration.ofHours(Math.max(1, properties.sessionTtlHours()));
		sessions.saveAndFlush(new WebSessionEntity(hash(token), userId, username == null ? DEFAULT_USERNAME : username, avatarUrl, devSession,
				json.writeValueAsString(oauthGuilds == null ? List.of() : oauthGuilds), Instant.now().plus(ttl)));
		setCookie(response, SESSION_COOKIE, token, ttl);
	}

	/** Signing out ends the session on the server: a copy of the cookie stops working too (R12). */
	void clearSession(HttpServletRequest request, HttpServletResponse response) {
		String token = cookieValue(request, SESSION_COOKIE);
		if (token != null && !token.isBlank()) {
			sessions.deleteByHash(hash(token));
		}
		setCookie(response, SESSION_COOKIE, "", Duration.ZERO);
	}

	Optional<WebSession> resolve(HttpServletRequest request) {
		String token = cookieValue(request, SESSION_COOKIE);
		if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
			return Optional.empty();
		}
		return sessions.findLive(hash(token))
				.map(w -> new WebSession(w.getUserId(), w.getUsername(), w.getAvatarUrl(), w.isDevSession(), w.getExpiresAt(),
						guilds(w.getOauthGuilds())))
				.filter(s -> !s.devSession() || properties.devLoginEnabled());
	}

	/** Expired sessions are useless (resolve ignores them); remove them hourly so the table stays small. */
	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
	void purgeExpired() {
		sessions.deleteExpired();
	}

	private List<OAuthGuild> guilds(String raw) {
		return List.of(json.readValue(raw, OAuthGuild[].class));
	}

	private static byte[] hash(String token) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	WebSession requireSession(HttpServletRequest request) {
		return resolve(request).orElseThrow(() -> new WebExceptions.UnauthorizedException("Sign in with Discord to continue."));
	}

	void requireCsrfHeader(HttpServletRequest request) {
		String value = request.getHeader(CSRF_HEADER);
		if (!CSRF_VALUE.equals(value)) {
			throw new WebExceptions.ForbiddenException("Missing security header.");
		}
	}

	String issueOAuthState(HttpServletResponse response) {
		byte[] bytes = new byte[OAUTH_STATE_BYTES];
		random.nextBytes(bytes);
		String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		String sig = signer.signWebToken("oauth|" + state);
		setCookie(response, OAUTH_STATE_COOKIE, state + "." + sig, OAUTH_STATE_TTL);
		return state;
	}

	boolean verifyOAuthState(HttpServletRequest request, HttpServletResponse response, String returnedState) {
		String raw = cookieValue(request, OAUTH_STATE_COOKIE);
		setCookie(response, OAUTH_STATE_COOKIE, "", Duration.ZERO);
		if (raw == null || returnedState == null || returnedState.isBlank()) {
			return false;
		}
		int dot = raw.lastIndexOf('.');
		if (dot <= 0) {
			return false;
		}
		String state = raw.substring(0, dot);
		String sig = raw.substring(dot + 1);
		return state.equals(returnedState) && signer.verifyWebToken("oauth|" + state, sig);
	}

	private void setCookie(HttpServletResponse response, String name, String value, Duration maxAge) {
		ResponseCookie cookie = ResponseCookie.from(name, value)
				.httpOnly(true)
				.secure(properties.secureCookies())
				.sameSite("Lax")
				.path("/")
				.maxAge(maxAge)
				.build();
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
	}

	private static String cookieValue(HttpServletRequest request, String name) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return null;
		}
		for (Cookie c : cookies) {
			if (name.equals(c.getName())) {
				return c.getValue();
			}
		}
		return null;
	}
}
