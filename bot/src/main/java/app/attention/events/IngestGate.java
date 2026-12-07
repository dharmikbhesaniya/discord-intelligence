package app.attention.events;

import java.util.Set;

/**
 * The ingestion checks V-ING-01..06 as one pure function. Order matters: the first failing check names
 * the reason (used for metrics and tests).
 */
final class IngestGate {

	enum Verdict {
		/** Store the revision including its (encrypted) text. */
		STORE,
		/** V-ING-06: nobody here opted in, so keep ids only, never text. */
		METADATA_ONLY,
		DROP_BOT, DROP_SYSTEM_MESSAGE, DROP_GUILD_INACTIVE, DROP_CHANNEL_NOT_INCLUDED, DROP_BOT_CANNOT_VIEW;

		boolean stored() {
			return this == STORE || this == METADATA_ONLY;
		}
	}

	/** Facts about the server and channel at the moment the message arrives. */
	record Context(boolean guildActiveAndEnabled, java.util.function.LongPredicate readsChannel, boolean botCanViewSource, long optedInMembers,
			Set<Long> allowedWebhookIds) {
	}

	private IngestGate() {
	}

	static Verdict check(IncomingMessage m, Context ctx) {
		boolean allowedWebhook = m.webhookId() != null && ctx.allowedWebhookIds().contains(m.webhookId());
		if ((m.authorIsBot() || m.webhookId() != null) && !allowedWebhook) {
			return Verdict.DROP_BOT;                              // V-ING-01
		}
		if (m.systemMessage()) {
			return Verdict.DROP_SYSTEM_MESSAGE;                   // V-ING-02
		}
		if (!ctx.guildActiveAndEnabled()) {
			return Verdict.DROP_GUILD_INACTIVE;                   // V-ING-03
		}
		if (!ctx.readsChannel().test(m.channelId())) {
			return Verdict.DROP_CHANNEL_NOT_INCLUDED;             // V-ING-04 (threads inherit their parent)
		}
		if (!ctx.botCanViewSource()) {
			return Verdict.DROP_BOT_CANNOT_VIEW;                  // V-ING-05
		}
		return ctx.optedInMembers() > 0 ? Verdict.STORE : Verdict.METADATA_ONLY;   // V-ING-06
	}
}
