package app.attention.attention;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import app.attention.events.JournalReader;
import app.attention.events.MessageJournaled;
import app.attention.understanding.EventSignals;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hands journaled messages to two bounded worker lanes (blueprint §10.2): urgent (urgent words, incidents and
 * security alerts, mentions) and normal, so a busy server never delays an outage alert behind chatter. A full
 * lane never blocks the gateway; the sweeper processes anything left unprocessed.
 */
@Component
class Pipeline {

	private static final Logger log = LoggerFactory.getLogger(Pipeline.class);

	private final AttentionEngine engine;
	private final JournalReader journal;
	private final PipelineProperties props;
	private final ThreadPoolExecutor urgent;
	private final ThreadPoolExecutor normal;
	private final java.util.concurrent.atomic.LongAdder rejected = new java.util.concurrent.atomic.LongAdder();

	Pipeline(AttentionEngine engine, JournalReader journal, PipelineProperties props, io.micrometer.core.instrument.MeterRegistry meters) {
		this.engine = engine;
		this.journal = journal;
		this.props = props;
		this.urgent = lane("urgent", props.urgentThreads(), props.queueCapacity());
		this.normal = lane("normal", props.normalThreads(), props.queueCapacity());
		meters.gauge("attention.lane.queued", java.util.List.of(io.micrometer.core.instrument.Tag.of("lane", "urgent")), urgent, e -> e.getQueue().size());
		meters.gauge("attention.lane.queued", java.util.List.of(io.micrometer.core.instrument.Tag.of("lane", "normal")), normal, e -> e.getQueue().size());
		io.micrometer.core.instrument.FunctionCounter.builder("attention.lane.rejected", rejected, java.util.concurrent.atomic.LongAdder::sum)
				.description("Messages a full lane refused; the sweeper processes them later").register(meters);
	}

	@EventListener
	void on(MessageJournaled event) {
		var m = event.message();
		if (!props.async()) {
			run(() -> engine.process(m));
			return;
		}
		EventSignals s = engine.laneSignals(m);
		boolean isUrgent = s.urgency() >= 0.5 || EventSignals.SEVERE.contains(s.eventType()) || !m.mentionedUsers().isEmpty();
		try {
			(isUrgent ? urgent : normal).execute(() -> run(() -> engine.process(m)));
		}
		catch (RejectedExecutionException e) {
			rejected.increment();
			log.warn("{} lane full; message {} will be processed by the sweeper", isUrgent ? "Urgent" : "Normal", m.eventId());
		}
	}

	/** Safety net: process revisions nobody handled (lane full, crash, restart). Old ones become backfill-like via their age. */
	@Scheduled(fixedDelayString = "PT30S", initialDelayString = "PT30S")
	void sweep() {
		for (var id : journal.unprocessed(200)) {
			journal.find(id).ifPresent(m -> run(() -> engine.process(m)));
		}
	}

	private static void run(Runnable r) {
		try {
			r.run();
		}
		catch (RuntimeException e) {
			log.error("Processing failed; the sweeper will retry", e);
		}
	}

	private static ThreadPoolExecutor lane(String name, int threads, int capacity) {
		return new ThreadPoolExecutor(threads, threads, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(capacity),
				Thread.ofVirtual().name("lane-" + name + "-", 0).factory(), new ThreadPoolExecutor.AbortPolicy());
	}
}
