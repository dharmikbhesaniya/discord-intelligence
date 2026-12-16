package app.attention.web;

import java.net.URI;
import java.util.List;

import app.attention.discordadapter.UserError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Authentication endpoints for Discord OAuth2 sign-in, bot invite URLs, and optional local dev sign-in. */
@RestController
class AuthController {

	record AuthUserDto(String userId, String username, String avatarUrl, boolean devSession) {
	}

	record AuthStateDto(
			boolean authenticated,
			AuthUserDto user,
			boolean oauthConfigured,
			boolean devLoginEnabled,
			String botInviteUrl,
			boolean discordConnected,
			boolean limitedMode,
			boolean modelAvailable) {
	}

	record DevLoginRequest(String userId, String username) {
	}

	private final WebProperties properties;
	private final WebSessionService sessions;
	private final DiscordOAuthService oauth;
	private final DiscordDirectory directory;

	AuthController(WebProperties properties, WebSessionService sessions, DiscordOAuthService oauth, DiscordDirectory directory) {
		this.properties = properties;
		this.sessions = sessions;
		this.oauth = oauth;
		this.directory = directory;
	}

	@GetMapping("/api/auth/me")
	AuthStateDto me(HttpServletRequest request) {
		var runtime = directory.runtimeInfo();
		AuthUserDto user = sessions.resolve(request)
				.map(s -> new AuthUserDto(String.valueOf(s.userId()), s.username(), s.avatarUrl(), s.devSession()))
				.orElse(null);
		return new AuthStateDto(
				user != null,
				user,
				oauth.isOauthConfigured(),
				properties.devLoginEnabled(),
				oauth.botInviteUrl(null),
				runtime.discordConnected(),
				runtime.limitedMode(),
				runtime.modelAvailable());
	}

	@GetMapping("/oauth2/login")
	ResponseEntity<Void> login(HttpServletResponse response) {
		String state = sessions.issueOAuthState(response);
		String target = oauth.loginAuthorizeUrl(state);
		return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, URI.create(target).toString()).build();
	}

	@GetMapping("/oauth2/callback")
	ResponseEntity<Void> callback(
			@RequestParam(required = false) String code,
			@RequestParam(required = false) String state,
			@RequestParam(required = false) String error,
			HttpServletRequest request,
			HttpServletResponse response) {
		if (error != null && !error.isBlank()) {
			return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/?authError=cancelled").build();
		}
		if (!sessions.verifyOAuthState(request, response, state) || code == null || code.isBlank()) {
			return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/?authError=invalid_state").build();
		}
		try {
			var identity = oauth.exchangeCode(code);
			sessions.createSession(response, identity.userId(), identity.username(), identity.avatarUrl(), false, identity.guilds());
			return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/").build();
		}
		catch (RuntimeException ex) {
			return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/?authError=exchange_failed").build();
		}
	}

	@PostMapping("/api/auth/dev-login")
	AuthStateDto devLogin(@RequestBody DevLoginRequest body, HttpServletRequest request, HttpServletResponse response) {
		sessions.requireCsrfHeader(request);
		if (!properties.devLoginEnabled()) {
			throw new WebExceptions.ForbiddenException("Local dev sign-in is disabled.");
		}
		long userId = parseSnowflake(body == null ? null : body.userId(), "Discord User ID");
		String name = body != null && body.username() != null && !body.username().isBlank()
				? body.username().strip()
				: "Local Tester (" + userId + ")";
		sessions.createSession(response, userId, name, null, true, List.of());
		var runtime = directory.runtimeInfo();
		return new AuthStateDto(
				true,
				new AuthUserDto(String.valueOf(userId), name, null, true),
				oauth.isOauthConfigured(),
				true,
				oauth.botInviteUrl(null),
				runtime.discordConnected(),
				runtime.limitedMode(),
				runtime.modelAvailable());
	}

	@PostMapping("/api/auth/logout")
	ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
		sessions.requireCsrfHeader(request);
		sessions.clearSession(request, response);
		return ResponseEntity.noContent().build();
	}

	private static long parseSnowflake(String raw, String field) {
		if (raw == null || raw.isBlank()) {
			throw new UserError(field + " is required.");
		}
		try {
			long id = Long.parseLong(raw.strip());
			if (id <= 0) {
				throw new UserError(field + " must be a positive Discord ID.");
			}
			return id;
		}
		catch (NumberFormatException e) {
			throw new UserError(field + " must be a valid numeric Discord ID.");
		}
	}
}
