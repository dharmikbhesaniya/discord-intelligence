package app.attention.web;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.events.ComponentSigner;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

/**
 * Signed {@code HttpOnly} session cookies backed by {@link ComponentSigner} (derived from {@code CONTENT_KEY})
 * plus server-side OAuth guild snapshots and CSRF verification for state-changing API requests.
 */
@Service
class WebSessionService {

	static final String SESSION_COOKIE = "ATTN_SESSION";
	static final String OAUTH_STATE_COOKIE = "ATTN_OAUTH_STATE";
	static final String CSRF_HEADER = "X-Requested-With";
	static final String CSRF_VALUE = "AttentionWeb";

	record OAuthGuild(long guildId, String name, String iconUrl, boolean canManage) {
	}

	record WebSession(long userId, String username, String avatarUrl, boolean devSession, Instant expiresAt,
			List<OAuthGuild> oauthGuilds) {
	}

	private final ComponentSigner signer;
	private final WebProperties properties;
	private final SecureRandom random = new SecureRandom();
	private final Map<Long, List<OAuthGuild>> guildCache = new ConcurrentHashMap<>();

	WebSessionService(ComponentSigner signer, WebProperties properties) {
		this.signer = signer;
		this.properties = properties;
	}

	void createSession(HttpServletResponse response, long userId, String username, String avatarUrl,
			boolean devSession, List<OAuthGuild> oauthGuilds) {
		guildCache.put(userId, oauthGuilds == null ? List.of() : List.copyOf(oauthGuilds));
		long exp = Instant.now().plus(Duration.ofHours(Math.max(1, properties.sessionTtlHours()))).getEpochSecond();
		String safeName = Base64.getUrlEncoder().withoutPadding()
				.encodeToString((username == null ? "Discord User" : username).getBytes(StandardCharsets.UTF_8));
		String safeAvatar = Base64.getUrlEncoder().withoutPadding()
				.encodeToString((avatarUrl == null ? "" : avatarUrl).getBytes(StandardCharsets.UTF_8));
		String payload = userId + "|" + safeName + "|" + safeAvatar + "|" + (devSession ? "1" : "0") + "|" + exp;
		String sig = signer.signWebToken(payload);
		setCookie(response, SESSION_COOKIE, payload + "." + sig, Duration.ofHours(Math.max(1, properties.sessionTtlHours())));
	}

	void clearSession(HttpServletRequest request, HttpServletResponse response) {
		resolve(request).ifPresent(s -> guildCache.remove(s.userId()));
		setCookie(response, SESSION_COOKIE, "", Duration.ZERO);
	}

	Optional<WebSession> resolve(HttpServletRequest request) {
		String raw = cookieValue(request, SESSION_COOKIE);
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		int dot = raw.lastIndexOf('.');
		if (dot <= 0) {
			return Optional.empty();
		}
		String payload = raw.substring(0, dot);
		String sig = raw.substring(dot + 1);
		if (!signer.verifyWebToken(payload, sig)) {
			return Optional.empty();
		}
		String[] parts = payload.split("\\|", -1);
		if (parts.length != 5) {
			return Optional.empty();
		}
		try {
			long userId = Long.parseLong(parts[0]);
			String username = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
			String avatarUrl = new String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8);
			boolean devSession = "1".equals(parts[3]);
			if (devSession && !properties.devLoginEnabled()) {
				return Optional.empty();
			}
			Instant expiresAt = Instant.ofEpochSecond(Long.parseLong(parts[4]));
			if (expiresAt.isBefore(Instant.now())) {
				return Optional.empty();
			}
			return Optional.of(new WebSession(userId, username, avatarUrl.isEmpty() ? null : avatarUrl, devSession,
					expiresAt, guildCache.getOrDefault(userId, List.of())));
		}
		catch (RuntimeException e) {
			return Optional.empty();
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
		byte[] bytes = new byte[24];
		random.nextBytes(bytes);
		String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		String sig = signer.signWebToken("oauth|" + state);
		setCookie(response, OAUTH_STATE_COOKIE, state + "." + sig, Duration.ofMinutes(10));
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
