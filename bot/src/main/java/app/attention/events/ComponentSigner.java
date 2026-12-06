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

	ComponentSigner(SecurityProperties properties) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(properties.contentKeyBytes(), "HmacSHA256"));
			this.key = new SecretKeySpec(mac.doFinal("component-signature-v1".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Signature over the action, the decision and the member it belongs to. */
	public String sign(String action, String decisionId, long userId) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(mac(action + "|" + decisionId + "|" + userId));
	}

	public boolean verify(String action, String decisionId, long userId, String signature) {
		byte[] expected = mac(action + "|" + decisionId + "|" + userId);
		try {
			return MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(signature));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	private byte[] mac(String payload) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(key);
			return Arrays.copyOf(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)), 16);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
