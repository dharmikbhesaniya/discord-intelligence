package app.attention.events;

import java.util.Base64;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param contentKey base64 of 32 random bytes (AES-256), from CONTENT_KEY. Generate with
 *                   {@code openssl rand -base64 32}. Losing it makes stored text unreadable, which is
 *                   acceptable: text is short-lived by design.
 */
@Validated
@ConfigurationProperties("attention.security")
public record SecurityProperties(String contentKey) {

	@AssertTrue(message = "attention.security.content-key must be base64 of 32 bytes (set CONTENT_KEY, e.g. `openssl rand -base64 32`)")
	public boolean isContentKeyValid() {
		try {
			return contentKey != null && Base64.getDecoder().decode(contentKey.strip()).length == 32;
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	byte[] contentKeyBytes() {
		return Base64.getDecoder().decode(contentKey.strip());
	}

	@Override
	public String toString() {
		return "SecurityProperties[contentKey=<hidden>]";
	}
}
