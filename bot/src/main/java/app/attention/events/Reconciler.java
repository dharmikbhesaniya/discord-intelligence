package app.attention.events;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import app.attention.guild.GuildService;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageHistory;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * F15: when a fresh gateway session starts (bot restart or long outage; short disconnects are replayed by
 * Discord itself), fetch messages posted since the last journaled one in each included channel, at most 100
 * per channel and only from the last hour. Edits and deletes during the outage are not recovered.
 */
@Component
class Reconciler extends ListenerAdapter {

	private static final Logger log = LoggerFactory.getLogger(Reconciler.class);

	private final GuildService guilds;
	private final EventJournal journal;
	private final IngestService ingest;

	Reconciler(GuildService guilds, EventJournal journal, IngestService ingest) {
		this.guilds = guilds;
		this.journal = journal;
		this.ingest = ingest;
	}

	@Override
	public void onGuildReady(GuildReadyEvent event) {
		Guild guild = event.getGuild();
		guilds.activePolicy(guild.getIdLong()).filter(p -> p.intelligenceEnabled()).ifPresent(policy -> {
			for (GuildMessageChannel channel : channelsInScope(guild, policy)) {
				long channelId = channel.getIdLong();
				boolean privateChannel = MessageMapper.isPrivate(channel);
				if (!guild.getSelfMember().hasAccess(channel)) {
					continue;                                           // hidden channels skipped
				}
				journal.lastMessageId(channelId).ifPresent(last -> MessageHistory.getHistoryAfter(channel, Long.toUnsignedString(last))
						.limit(BackfillPlanner.MAX_MESSAGES_PER_CHANNEL)
						.queue(history -> {
							var fetched = history.getRetrievedHistory().stream()
									.map(m -> MessageMapper.from(m, IncomingMessage.Origin.BACKFILL)).toList();
							var selected = BackfillPlanner.select(fetched, last, OffsetDateTime.now(ZoneOffset.UTC));
							selected.forEach(m -> ingest.onCreate(m, true, privateChannel));
							if (!selected.isEmpty()) {
								log.info("Caught up {} message(s) in channel {}", selected.size(), channelId);
							}
						}, err -> log.warn("Catch-up failed in channel {}: {}", channelId, err.getMessage())));
			}
		});
	}

	/** Text and announcement channels the policy reads (forums have no top-level messages; deleted channels drop out). */
	static java.util.List<GuildMessageChannel> channelsInScope(Guild guild, app.attention.guild.GuildPolicy policy) {
		if (!policy.allChannels()) {
			return policy.includedChannels().stream().map(id -> guild.getChannelById(GuildMessageChannel.class, id))
					.filter(java.util.Objects::nonNull).toList();
		}
		return java.util.stream.Stream.concat(guild.getTextChannels().stream(), guild.getNewsChannels().stream())
				.map(c -> (GuildMessageChannel) c)
				.filter(c -> policy.reads(c.getIdLong(), MessageMapper.isPrivate(c))).toList();
	}
}
