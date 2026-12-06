package app.attention.attention;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import app.attention.events.JournaledMessage;
import app.attention.text.Tokens;
import app.attention.understanding.EventSignals;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Groups a burst of messages about the same thing into one event cluster (blueprint §6.4), so a 20-message
 * incident notifies once. Incidents and security alerts cluster per channel/thread for 60 minutes; other types
 * also by topic for 10 minutes. A later message escalates the cluster when urgency rises by ≥ 0.2.
 */
@Component
class ClusterService {

	static final List<String> RESOLVED_TERMS = List.of("resolved", "recovered", "back to normal", "back up", "fixed", "all clear", "rolled back");

	record Assignment(UUID clusterId, boolean escalation, boolean resolved) {
	}

	private final JdbcClient jdbc;

	ClusterService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Assignment assign(JournaledMessage m, EventSignals s) {
		boolean severe = EventSignals.SEVERE.contains(s.eventType());
		byte[] fp = fingerprint(m, s, severe);
		int windowMinutes = severe ? 60 : 10;
		boolean resolves = resolves(m.text());
		Optional<Object[]> existing = jdbc.sql("""
				select cluster_id, max_urgency, state from event_cluster
				where fingerprint = ? and last_seen >= now() - make_interval(mins => ?)
				order by last_seen desc limit 1 for update""")
				.params(fp, windowMinutes)
				.query((rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getDouble(2), rs.getString(3) })
				.optional();
		if (existing.isEmpty()) {
			UUID id = jdbc.sql("""
					insert into event_cluster (guild_id, channel_id, thread_id, fingerprint, event_type, state, max_urgency)
					values (?, ?, ?, ?, ?, 'OPEN', ?) returning cluster_id""")
					.params(m.guildId(), m.channelId(), m.threadId(), fp, s.eventType(), s.urgency()).query(UUID.class).single();
			return new Assignment(id, false, false);
		}
		UUID id = (UUID) existing.get()[0];
		double max = (double) existing.get()[1];
		String previous = (String) existing.get()[2];
		// A new non-resolution message after a resolution reopens the cluster, and that counts as an escalation
		// ("it's down again" must reach people even if they were told about the first outage minutes ago).
		boolean reopened = "RESOLVED".equals(previous) && !resolves;
		boolean escalation = s.urgency() >= max + 0.2 || reopened;
		String state = resolves ? "RESOLVED" : escalation ? "ESCALATED" : previous;
		jdbc.sql("update event_cluster set last_seen = now(), max_urgency = greatest(max_urgency, ?), state = ? where cluster_id = ?")
				.params(s.urgency(), state, id).update();
		return new Assignment(id, escalation, resolves);
	}

	static boolean resolves(String text) {
		String joined = " " + String.join(" ", Tokens.of(text)) + " ";
		return RESOLVED_TERMS.stream().anyMatch(t -> joined.contains(" " + Tokens.key(t) + " "));
	}

	private static byte[] fingerprint(JournaledMessage m, EventSignals s, boolean severe) {
		String key = m.guildId() + "|" + m.channelId() + "|" + m.threadId() + "|" + s.eventType() + (severe ? "" : "|" + String.join(",", s.topics()));
		try {
			return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
