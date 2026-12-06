package app.attention.understanding;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

/** A local stand-in for api.typesafe.ai that returns scripted responses and records the last request. */
final class FakeJevServer implements AutoCloseable {

	final HttpServer server;
	final AtomicReference<String> lastBody = new AtomicReference<>();
	final AtomicReference<String> lastAuth = new AtomicReference<>();
	volatile int status = 200;
	volatile String response = "";
	volatile long delayMs = 0;

	FakeJevServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/systemone", ex -> {
			lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			lastAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
			try {
				Thread.sleep(delayMs);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] out = response.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "application/json");
			ex.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
			if (out.length > 0) {
				ex.getResponseBody().write(out);
			}
			ex.close();
		});
		server.start();
	}

	String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	/** A response in the shape documented on docs.typesafe.ai (choice + two scores). */
	static String answer(String type, double confidence, double urgencyLevel, double actionLevel) {
		return """
				{"model":"jev-1.14.0","answers":{
				 "event_type":{"type":"choice","choice":"%s","confidence":%s,"probabilities":{"%s":%s}},
				 "urgency":{"type":"score","score":%s,"confidence":0.8,"legend":{"0":"a","1":"b","2":"c","3":"d"},"probabilities":{"0":0.1}},
				 "actionability":{"type":"score","score":%s,"confidence":0.8,"legend":{"0":"a","1":"b","2":"c","3":"d"},"probabilities":{"0":0.1}}},
				 "usage":{"input_tokens":428,"output_tokens":73}}""".formatted(type, confidence, type, confidence, urgencyLevel, actionLevel);
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
