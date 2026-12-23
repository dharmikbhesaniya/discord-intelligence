package app.attention.understanding;

/**
 * DEV-17: what a private check of an AI service found. {@code detail} is short and never contains a key (e.g. "HTTP 401",
 * "timeout").
 */
public record ProviderHealth(State state, String detail) {

	public enum State {
		/** The service answered with this key. */
		WORKING,
		/** The service refused the key (HTTP 401/403): it won't work until the key is replaced. */
		KEY_REJECTED,
		/** No usable answer (network, timeout, 5xx): may be temporary. */
		UNREACHABLE
	}

	public static ProviderHealth working() {
		return new ProviderHealth(State.WORKING, "");
	}

	public static ProviderHealth rejected(String detail) {
		return new ProviderHealth(State.KEY_REJECTED, detail);
	}

	public static ProviderHealth unreachable(String detail) {
		return new ProviderHealth(State.UNREACHABLE, detail);
	}

	/** From an HTTP status: 2xx working, 401/403 rejected, anything else unreachable. */
	static ProviderHealth fromStatus(int status) {
		if (status >= 200 && status < 300) {
			return working();
		}
		return status == 401 || status == 403 ? rejected("HTTP " + status) : unreachable("HTTP " + status);
	}

	/** A GET with the given headers (e.g. a free model list), classified by its status; never throws. */
	static ProviderHealth get(String url, java.time.Duration timeout, String... headers) {
		try {
			java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder().connectTimeout(timeout).build();
			java.net.http.HttpRequest.Builder b = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(timeout).GET();
			for (int i = 0; i + 1 < headers.length; i += 2) {
				b.header(headers[i], headers[i + 1]);
			}
			return fromStatus(http.send(b.build(), java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode());
		}
		catch (java.net.http.HttpTimeoutException e) {
			return unreachable("timeout");
		}
		catch (java.io.IOException | RuntimeException e) {
			return unreachable(e.getClass().getSimpleName());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return unreachable("interrupted");
		}
	}
}
