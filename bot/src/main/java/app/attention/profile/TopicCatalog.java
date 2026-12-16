package app.attention.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Topics members can pick in one server: the built-in ones plus topics the server's admins added (P63), e.g.
 * "qa" → [qa, staging, test env]. Server topics can't reuse a built-in id.
 */
@Service
public class TopicCatalog {

	public static final int MAX_SERVER_TOPICS = 25;
	public static final int MAX_TERMS = 20;

	private final DefaultTopics defaults;
	private final JdbcClient jdbc;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;

	TopicCatalog(DefaultTopics defaults, JdbcClient jdbc, AuditLog audit, ApplicationEventPublisher events) {
		this.defaults = defaults;
		this.jdbc = jdbc;
		this.audit = audit;
		this.events = events;
	}

	/** Server topic id → match terms, in creation order. */
	public Map<String, List<String>> serverTopics(long guildId) {
		Map<String, List<String>> out = new LinkedHashMap<>();
		jdbc.sql("select topic_id, terms from guild_topic where guild_id = ? order by created_at, topic_id").param(guildId)
				.query(rs -> {
					out.put(rs.getString(1), List.of((String[]) rs.getArray(2).getArray()));
				});
		return out;
	}

	public List<String> defaultIds() {
		return defaults.ids();
	}

	public boolean contains(long guildId, String topic) {
		return defaults.contains(topic) || serverTopics(guildId).containsKey(topic);
	}

	/** Match terms of a topic in this server (built-in or server-defined). */
	public List<String> terms(long guildId, String topic) {
		return defaults.contains(topic) ? defaults.terms(topic) : serverTopics(guildId).getOrDefault(topic, List.of());
	}

	/** Term lookup for compiling a server's rule index: one query, then in-memory. */
	public java.util.function.Function<String, Iterable<String>> termsFor(long guildId) {
		Map<String, List<String>> server = serverTopics(guildId);
		return topic -> defaults.contains(topic) ? defaults.terms(topic) : server.getOrDefault(topic, List.of());
	}

	/** Add or replace a server topic. {@code rawTerms} is a comma list; the topic name itself always counts as a term. */
	@Transactional
	public List<String> put(long guildId, long actorId, String rawId, String rawTerms) {
		String id = rawId == null ? "" : rawId.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
		if (!id.matches("[a-z0-9][a-z0-9-]{1,31}")) {
			throw new UserError("A topic name is 2–32 characters: letters, digits and dashes (e.g. `qa`, `payments`, `prod-env`).");
		}
		if (defaults.contains(id)) {
			throw new UserError("`" + id + "` is already a built-in topic.");
		}
		List<String> terms = new ArrayList<>();
		terms.add(id.replace('-', ' '));
		for (String t : Keywords.parse(rawTerms)) {
			if (!terms.contains(t)) {
				terms.add(t);
			}
		}
		if (terms.size() > MAX_TERMS) {
			throw new UserError("A topic can have at most " + MAX_TERMS + " words or phrases.");
		}
		Map<String, List<String>> existing = serverTopics(guildId);
		if (!existing.containsKey(id) && existing.size() >= MAX_SERVER_TOPICS) {
			throw new UserError("A server can define at most " + MAX_SERVER_TOPICS + " topics. Remove one first.");
		}
		jdbc.sql("""
				insert into guild_topic (guild_id, topic_id, terms, created_by) values (?, ?, ?, ?)
				on conflict (guild_id, topic_id) do update set terms = excluded.terms""")
				.params(guildId, id, terms.toArray(String[]::new), actorId).update();
		audit.record(guildId, actorId, "TOPIC_DEFINED", Map.of("topic", id, "terms", terms.size()));
		events.publishEvent(new ProfileChanged(guildId, 0));
		return terms;
	}

	/** Remove a server topic and take it out of every member's watched/muted topics and rules in this server. */
	@Transactional
	public boolean remove(long guildId, long actorId, String rawId) {
		String id = rawId == null ? "" : rawId.strip().toLowerCase(Locale.ROOT);
		int n = jdbc.sql("delete from guild_topic where guild_id = ? and topic_id = ?").params(guildId, id).update();
		if (n == 0) {
			return false;
		}
		jdbc.sql("""
				update attention_rule set condition = jsonb_set(condition, '{topics}',
				    (select coalesce(jsonb_agg(t), '[]'::jsonb) from jsonb_array_elements(condition->'topics') t where t <> to_jsonb(?::text))),
				    updated_at = now()
				where guild_id = ? and kind in ('TOPIC', 'COMPOSITE') and condition->'topics' @> jsonb_build_array(?::text)""")
				.params(id, guildId, id).update();
		audit.record(guildId, actorId, "TOPIC_REMOVED", Map.of("topic", id));
		events.publishEvent(new ProfileChanged(guildId, 0));
		return true;
	}
}
