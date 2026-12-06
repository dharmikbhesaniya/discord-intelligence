package app.attention.events;

import java.text.Normalizer;

/** V-ING-09: NFKC, no zero-width or control characters (except new lines and tabs), at most 4,000 characters. */
final class ContentNormalizer {

	static final int MAX_CHARS = 4000;

	private ContentNormalizer() {
	}

	static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		String s = Normalizer.normalize(raw, Normalizer.Form.NFKC)
				// zero-width space/joiners, word joiner, BOM, soft hyphen, bidi controls
				.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\uFEFF\\u00AD]", "")
				// C0/C1 controls except \t \n \r
				.replaceAll("[\\p{Cc}&&[^\\t\\n\\r]]", "")
				.strip();
		if (s.length() > MAX_CHARS) {
			int end = MAX_CHARS;
			if (Character.isHighSurrogate(s.charAt(end - 1))) {
				end--;
			}
			s = s.substring(0, end);
		}
		return s;
	}
}
