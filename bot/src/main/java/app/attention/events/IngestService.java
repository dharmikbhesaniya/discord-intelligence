package app.attention.events;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import app.attention.guild.GuildPolicy;
import app.attention.guild.GuildService;
import app.attention.guild.OptedInCounter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Ingestion entry point (blueprint F4 first half, F5, F6, F15). Runs on the gateway thread and does only
 * cheap checks plus one insert, so it never delays Discord events. Understanding and decisions run later
 * (M5) from the journal.
 */
@Service
public class IngestService {

	private static final Logger log = LoggerFactory.getLogger(IngestService.class);

	private final GuildService guilds;
	private final OptedInCounter optedIn;
	private final EventJournal journal;
	private final Set<Long> allowedWebhooks;
	private final MeterRegistry meters;
	private final Set<Long> warnedEmptyContent = ConcurrentHashMap.newKeySet();
	private final ApplicationEventPublisher events;

	private final boolean limitedMode;
	private final app.attention.enrollment.OptedInMembers optedInMembers;

	IngestService(GuildService guilds, OptedInCounter optedIn, EventJournal journal, IngestProperties properties, MeterRegistry meters,
			ApplicationEventPublisher events, app.attention.enrollment.OptedInMembers optedInMembers,
			@org.springframework.beans.factory.annotation.Value("${attention.discord.message-content-intent:true}") boolean contentIntent) {
		this.events = events;
		this.limitedMode = !contentIntent;
		this.optedInMembers = optedInMembers;
		this.guilds = guilds;
		this.optedIn = optedIn;
		this.journal = journal;
		this.allowedWebhooks = Set.copyOf(properties.allowedWebhookIds());
		this.meters = meters;
	}

	/** Channel privacy unknown: treated as private, so all-channels mode only reads it if private channels are allowed. */
	public IngestGate.Verdict onCreate(IncomingMessage m, boolean botCanViewSource) {
		return handle(m, botCanViewSource, true, false);
	}

	public IngestGate.Verdict onEdit(IncomingMessage m, boolean botCanViewSource) {
		return handle(m, botCanViewSource, true, true);
	}

	/** @param privateChannel @everyone can't see the channel (threads: their parent) */
	public IngestGate.Verdict onCreate(IncomingMessage m, boolean botCanViewSource, boolean privateChannel) {
		return handle(m, botCanViewSource, privateChannel, false);
	}

	public IngestGate.Verdict onEdit(IncomingMessage m, boolean botCanViewSource, boolean privateChannel) {
		return handle(m, botCanViewSource, privateChannel, true);
	}

	/** Whether this message is already journaled with text (so "Track this" has nothing to add). */
	public boolean hasText(long messageId) {
		return journal.hasText(messageId);
	}

	/** Deletes are applied whatever the current policy: if we hold text for a deleted message, it goes now. */
	public void onDelete(long messageId) {
		journal.guildOf(messageId).ifPresent(guildId -> {
			if (journal.delete(messageId)) {
				meters.counter("attention.ingest.deletes").increment();
				events.publishEvent(new MessageDeleted(guildId, messageId));
			}
		});
	}

	private IngestGate.Verdict handle(IncomingMessage m, boolean botCanViewSource, boolean privateChannel, boolean edit) {
		Optional<GuildPolicy> policy = guilds.activePolicy(m.guildId());
		boolean enabled = policy.map(GuildPolicy::intelligenceEnabled).orElse(false);
		long channelId = m.channelId();
		String origin = m.origin().name();
		// Age-restricted (NSFW) channels: not read at all unless the server's admin turned them on.
		boolean ageBlocked = m.extras().ageRestricted() && !policy.map(p -> p.sources().ageRestricted()).orElse(false);
		boolean reads = !ageBlocked && policy.map(p -> p.readsSource(channelId, privateChannel, origin)).orElse(false);
		long members = enabled && reads ? optedIn.countOptedIn(m.guildId()) : 0;
		IngestGate.Verdict verdict = IngestGate.check(m,
				new IngestGate.Context(enabled, ch -> reads, botCanViewSource, members, allowedWebhooks));
		meters.counter("attention.ingest.events", "verdict", verdict.name(), "op", edit ? "EDIT" : "CREATE").increment();
		if (!verdict.stored()) {
			return verdict;
		}
		boolean storeContent = verdict == IngestGate.Verdict.STORE;
		int ttl = policy.get().contentTtlHours();
		m = withOptedInMentionsOnly(withSources(m, policy.get().sources()));
		Optional<UUID> id = edit ? journal.edit(m, storeContent, ttl) : journal.create(m, storeContent, ttl);
		if (storeContent && id.isPresent()) {
			checkContentIntent(m);
			int revision = edit ? journal.revisionOf(id.get()) : 1;
			events.publishEvent(new MessageJournaled(new JournaledMessage(id.get(), m.guildId(), m.channelId(), m.threadId(),
					m.messageId(), revision, edit ? "EDIT" : "CREATE", m.origin().name(), m.authorId(), m.createdAt(),
					ContentNormalizer.normalize(m.content()), m.mentionedUsers(), m.mentionedRoles(), m.mentionsEveryone(),
					java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC))));
		}
		return verdict;
	}

	/** The most text a message becomes with its extra sources (the plain text itself is never cut here). */
	static final int MAX_EXTRA_CHARS = 2000;

	/**
	 * DEV-27: the message text plus the sources this server's admin turned on: rich embeds, attachment file names, forum
	 * tags. The result is journaled, redacted for AI and kept or purged exactly like plain text.
	 */
	static IncomingMessage withSources(IncomingMessage m, app.attention.guild.GuildPolicy.Sources s) {
		IncomingMessage.Extras x = m.extras();
		StringBuilder extra = new StringBuilder();
		if (s.embeds()) {
			x.embedTexts().stream().filter(t -> t != null && !t.isBlank()).forEach(t -> extra.append('\n').append(t.strip()));
		}
		if (s.attachmentNames() && !x.attachmentNames().isEmpty()) {
			extra.append("\nattachment: ").append(String.join(", ", x.attachmentNames()));
		}
		if (s.forumTags() && !x.forumTags().isEmpty()) {
			extra.append("\nforum tags: ").append(String.join(", ", x.forumTags()));
		}
		if (extra.isEmpty()) {
			return m;
		}
		String added = extra.length() > MAX_EXTRA_CHARS ? extra.substring(0, MAX_EXTRA_CHARS) : extra.toString();
		String content = m.content() == null ? "" : m.content();
		return m.withContent((content + added).strip());
	}

	/**
	 * V-PRIV-04: nothing about members who never opted in is stored beyond the author id. Mentions are only used to
	 * reach opted-in members, so mentions of anyone else are dropped before journaling.
	 */
	private IncomingMessage withOptedInMentionsOnly(IncomingMessage m) {
		if (m.mentionedUsers().isEmpty()) {
			return m;
		}
		var members = optedInMembers.of(m.guildId());
		var kept = m.mentionedUsers().stream().filter(members::contains).toList();
		return kept.size() == m.mentionedUsers().size() ? m : new IncomingMessage(m.guildId(), m.channelId(), m.threadId(), m.messageId(),
				m.authorId(), m.authorIsBot(), m.webhookId(), m.systemMessage(), m.createdAt(), m.editedAt(), m.content(), kept,
				m.mentionedRoles(), m.mentionsEveryone(), m.replyToMessageId(), m.attachments(), m.embeds(), m.stickers(), m.origin());
	}

	/** V-ING-10: a human message with no text, files, embeds or stickers means the Message Content intent is missing. */
	private void checkContentIntent(IncomingMessage m) {
		boolean empty = (m.content() == null || m.content().isBlank()) && m.attachments() == 0 && m.embeds() == 0 && m.stickers() == 0;
		if (empty) {
			meters.counter("attention.ingest.empty_content").increment();
			if (!limitedMode && warnedEmptyContent.add(m.guildId())) {
				log.warn("Guild {}: received a message with no content at all. Is the MESSAGE CONTENT intent enabled?", m.guildId());
			}
		}
	}
}
