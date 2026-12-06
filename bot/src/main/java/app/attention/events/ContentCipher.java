package app.attention.events;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Encrypts message text at rest (blueprint §12). Format: {@code [keyId:1][iv:12][ciphertext+tag]}; the key id
 * byte allows rotation later. The content hash is an HMAC with a key derived from the content key, so equal
 * texts can be detected without storing a guessable plain hash.
 */
@Component
class ContentCipher {

	static final byte KEY_ID = 1;
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKeySpec key;
	private final SecretKeySpec macKey;
	private final SecureRandom random = new SecureRandom();

	ContentCipher(SecurityProperties properties) {
		byte[] raw = properties.contentKeyBytes();
		this.key = new SecretKeySpec(raw, "AES");
		this.macKey = new SecretKeySpec(hmac(new SecretKeySpec(raw, "HmacSHA256"), "content-hash-v1".getBytes(StandardCharsets.UTF_8)),
				"HmacSHA256");
	}

	byte[] encrypt(String plain) {
		try {
			byte[] iv = new byte[IV_BYTES];
			random.nextBytes(iv);
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			c.updateAAD(new byte[] { KEY_ID });
			byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(1 + IV_BYTES + ct.length).put(KEY_ID).put(iv).put(ct).array();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("encryption failed", e);
		}
	}

	String decrypt(byte[] blob) {
		if (blob == null || blob.length < 1 + IV_BYTES + TAG_BITS / 8 || blob[0] != KEY_ID) {
			throw new IllegalArgumentException("not a supported ciphertext");
		}
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, blob, 1, IV_BYTES));
			c.updateAAD(new byte[] { blob[0] });
			byte[] plain = c.doFinal(Arrays.copyOfRange(blob, 1 + IV_BYTES, blob.length));
			return new String(plain, StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalArgumentException("ciphertext was altered or the key is wrong", e);
		}
	}

	byte[] hash(String normalized) {
		return hmac(macKey, normalized.getBytes(StandardCharsets.UTF_8));
	}

	private static byte[] hmac(SecretKeySpec k, byte[] data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(k);
			return mac.doFinal(data);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("hmac failed", e);
		}
	}
}
