package app.attention.events;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Signs button ids on DMs (V-DLV-08, V-FB-01) so nobody can forge or reuse them for another member's decision.
 * The key is derived from the content key, so no extra secret is needed. Signatures are 16 bytes, base64url.
 */
@Component
public class ComponentSigner {

	private final SecretKeySpec key;
	private final SecretKeySpec webKey;

	ComponentSigner(SecurityProperties properties) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(properties.contentKeyBytes(), "HmacSHA256"));
			this.key = new SecretKeySpec(mac.doFinal("component-signature-v1".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
			this.webKey = new SecretKeySpec(mac.doFinal("web-session-v1".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Signature over the action, the decision and the member it belongs to. */
	public String sign(String action, String decisionId, long userId) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(mac(key, action + "|" + decisionId + "|" + userId, 16));
	}

	public boolean verify(String action, String decisionId, long userId, String signature) {
		byte[] expected = mac(key, action + "|" + decisionId + "|" + userId, 16);
		try {
			return MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(signature));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** Full-strength HMAC-SHA256 signature for web session cookies (domain-separated from DM buttons). */
	public String signWebToken(String payload) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(mac(webKey, payload, 32));
	}

	public boolean verifyWebToken(String payload, String signature) {
		if (payload == null || signature == null || signature.isBlank()) {
			return false;
		}
		byte[] expected = mac(webKey, payload, 32);
		try {
			return MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(signature));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	private byte[] mac(SecretKeySpec signingKey, String payload, int len) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(signingKey);
			return Arrays.copyOf(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)), len);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
