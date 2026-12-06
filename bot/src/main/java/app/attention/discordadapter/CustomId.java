package app.attention.discordadapter;

import java.util.Arrays;
import java.util.List;

/** Parsed component custom id: {@code prefix:action[:arg...]}. */
public record CustomId(String prefix, String action, List<String> args) {

	public static final int MAX_LENGTH = 100;

	public static String of(String prefix, String action, Object... args) {
		StringBuilder sb = new StringBuilder(prefix).append(':').append(action);
		for (Object a : args) {
			sb.append(':').append(a);
		}
		if (sb.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("custom id longer than 100 characters: " + sb);
		}
		return sb.toString();
	}

	public static CustomId parse(String raw) {
		String[] parts = raw.split(":");
		if (parts.length < 2) {
			throw new IllegalArgumentException("malformed custom id: " + raw);
		}
		return new CustomId(parts[0], parts[1], List.copyOf(Arrays.asList(parts).subList(2, parts.length)));
	}

	public String arg(int i) {
		return args.get(i);
	}

	@Override
	public String toString() {
		return prefix + ":" + action + (args.isEmpty() ? "" : ":" + String.join(":", args));
	}
}
