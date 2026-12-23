package app.attention.understanding;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** A writer (Claude or ChatGPT) stand-in whose answers tests script per purpose; records every request. Never calls the network. */
public class ScriptedWriter implements WriterGateway {

	public volatile boolean fail;
	public volatile String provider = "claude";
	public final List<Ask> asks = new CopyOnWriteArrayList<>();
	public final Map<String, Function<Ask, String>> answers = new ConcurrentHashMap<>();

	public ScriptedWriter() {
		reset();
	}

	@Override
	public String provider() {
		return provider;
	}

	@Override
	public String model() {
		return "openai".equals(provider) ? "gpt-6-luna" : "claude-haiku-5-5";
	}

	/** DEV-18: the timeout of the last request. */
	public volatile Duration lastTimeout;

	@Override
	public String ask(Ask ask, Duration timeout) {
		asks.add(ask);
		lastTimeout = timeout;
		if (fail) {
			throw new DecisionModel.ModelUnavailable("scripted failure");
		}
		Function<Ask, String> answer = answers.get(ask.purpose());
		if (answer == null) {
			throw new DecisionModel.ModelUnavailable("no scripted answer for " + ask.purpose());
		}
		return answer.apply(ask);
	}

	public List<Ask> asks(String purpose) {
		return asks.stream().filter(a -> a.purpose().equals(purpose)).toList();
	}

	public void reset() {
		fail = false;
		provider = "claude";
		asks.clear();
		answers.clear();
		answers.put("summary", a -> "{\"summary\":\"\"}");
		answers.put("rule_draft", a -> "{\"understood\":false,\"name\":\"\",\"phrases\":[],\"all_phrases\":false,\"topics\":[],"
				+ "\"event_types\":[],\"channels\":[],\"action\":\"IMPORTANT\"}");
	}
}
