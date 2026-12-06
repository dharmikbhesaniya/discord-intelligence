package app.attention.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import app.attention.IntegrationTest;
import org.junit.jupiter.api.Test;

class ContentCipherTests {

	final ContentCipher cipher = new ContentCipher(new SecurityProperties(IntegrationTest.TEST_CONTENT_KEY));
	final ContentCipher otherKey = new ContentCipher(new SecurityProperties("AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="));

	@Test
	void roundTripsAndNeverStoresPlainText() {
		byte[] blob = cipher.encrypt("Production Redis is down");
		assertThat(new String(blob, StandardCharsets.ISO_8859_1)).doesNotContain("Redis");
		assertThat(cipher.decrypt(blob)).isEqualTo("Production Redis is down");
	}

	@Test
	void sameTextEncryptsDifferentlyEachTime() {
		assertThat(cipher.encrypt("same")).isNotEqualTo(cipher.encrypt("same"));
	}

	@Test
	void tamperingOrWrongKeyIsDetected() {
		byte[] blob = cipher.encrypt("secret");
		blob[blob.length - 1] ^= 1;
		assertThatThrownBy(() -> cipher.decrypt(blob)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> otherKey.decrypt(cipher.encrypt("secret"))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void hashIsStableButKeyed() {
		assertThat(cipher.hash("redis is down")).isEqualTo(cipher.hash("redis is down"));
		assertThat(cipher.hash("redis is down")).isNotEqualTo(cipher.hash("redis is up"));
		assertThat(cipher.hash("redis is down")).isNotEqualTo(otherKey.hash("redis is down"));
	}

	@Test
	void keyMustBe32Bytes() {
		assertThat(new SecurityProperties(IntegrationTest.TEST_CONTENT_KEY).isContentKeyValid()).isTrue();
		assertThat(new SecurityProperties("c2hvcnQ=").isContentKeyValid()).isFalse();
		assertThat(new SecurityProperties("not base64!").isContentKeyValid()).isFalse();
		assertThat(new SecurityProperties(null).isContentKeyValid()).isFalse();
		assertThat(new SecurityProperties(IntegrationTest.TEST_CONTENT_KEY).toString()).doesNotContain(IntegrationTest.TEST_CONTENT_KEY);
	}
}
