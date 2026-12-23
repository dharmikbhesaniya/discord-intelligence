package app.attention.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.attention.audit.AuditLog;
import app.attention.discordadapter.UserError;
import org.springframework.context.ApplicationEventPublisher;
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

	/** A server topic id: lower-case letters, digits and dashes (also a database constraint). */
	private static final String TOPIC_ID_PATTERN = "[a-z0-9][a-z0-9-]{1,31}";

	private final DefaultTopics defaults;
	private final GuildTopicRepository topics;
	private final AttentionRuleRepository rules;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;

	TopicCatalog(DefaultTopics defaults, GuildTopicRepository topics, AttentionRuleRepository rules, AuditLog audit,
			ApplicationEventPublisher events) {
		this.defaults = defaults;
		this.topics = topics;
		this.rules = rules;
		this.audit = audit;
		this.events = events;
	}

	/** Server topic id → match terms, in creation order. */
	public Map<String, List<String>> serverTopics(long guildId) {
		Map<String, List<String>> out = new LinkedHashMap<>();
		topics.findByGuildIdOrderByCreatedAtAscTopicIdAsc(guildId).forEach(t -> out.put(t.getTopicId(), t.getTerms()));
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
		if (!id.matches(TOPIC_ID_PATTERN)) {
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
		topics.upsert(guildId, id, terms.toArray(String[]::new), actorId);
		audit.record(guildId, actorId, "TOPIC_DEFINED", Map.of("topic", id, "terms", terms.size()));
		events.publishEvent(new ProfileChanged(guildId, 0));
		return terms;
	}

	/** Remove a server topic and take it out of every member's watched/muted topics and rules in this server. */
	@Transactional
	public boolean remove(long guildId, long actorId, String rawId) {
		String id = rawId == null ? "" : rawId.strip().toLowerCase(Locale.ROOT);
		int n = topics.deleteTopic(guildId, id);
		if (n == 0) {
			return false;
		}
		rules.removeTopic(guildId, id);
		audit.record(guildId, actorId, "TOPIC_REMOVED", Map.of("topic", id));
		events.publishEvent(new ProfileChanged(guildId, 0));
		return true;
	}
}
