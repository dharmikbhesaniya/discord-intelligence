import { Check, Lock } from 'lucide-react';
import { api } from '../../api';
import { ChannelLabel } from '../../shared/ChannelLabel';
import { OptionCard } from '../../shared/OptionCard';
import { toggle } from '../../shared/lists';
import { SwitchRow } from '../../shared/Ui';
import type { AdminTabProps } from './useAdminWorkspace';

/** Core server controls, extra message sources and which channels the bot reads. */
export function PolicyTab({ a, ws, guildId, onNotify, onServersChanged }: AdminTabProps) {
  const {
    setWs, busy, intelligenceEnabled, setIntelligenceEnabled, allowDm, setAllowDm, allowModel, setAllowModel,
    confirmModelNotice, setConfirmModelNotice, allChannels, setAllChannels, excludePrivate, setExcludePrivate,
    retentionDays, setRetentionDays, contentTtlHours, setContentTtlHours, includedChannelIds,
    setIncludedChannelIds, excludedChannelIds, setExcludedChannelIds, sources, setSources, channelFilter,
    setChannelFilter, syncPolicy, filteredChannels, runAction,
  } = a;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div className="row-between">
          <div>
            <h2>Core Server Controls</h2>
            <p className="subtle">
              Changes apply atomically and use optimistic locking (version {ws.policy.version}).
            </p>
          </div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={() =>
              runAction(async () => {
                const updated = await api.updateAdminPolicy(guildId, {
                  version: ws.policy.version,
                  intelligenceEnabled,
                  allowDm,
                  allowModel,
                  confirmModelNotice,
                  allChannels,
                  excludePrivate,
                  retentionDays,
                  contentTtlHours,
                  includedChannelIds,
                  excludedChannelIds,
                  sources,
                });
                setWs(updated);
                syncPolicy(updated);
                onNotify('success', 'Server policy updated.');
                onServersChanged();
              })
            }
          >
            {busy ? 'Saving…' : 'Save Server Policy'}
          </button>
        </div>

        <div className="stack-sm">
          <SwitchRow
            label="Enable Attention Intelligence"
            description="Allows members to opt in and lets the bot process messages in permitted channels."
            checked={intelligenceEnabled}
            onChange={setIntelligenceEnabled}
          />
          <SwitchRow
            label="Allow Direct Messages"
            description="Send immediate alerts and daily digests via Discord DM. When off, matches stay in the member inbox only."
            checked={allowDm}
            onChange={setAllowDm}
          />
          <SwitchRow
            label="Optional AI help (Jev + Claude or ChatGPT)"
            description={
              ws.modelAvailable
                ? 'Only where the rules are unsure, with daily limits: Jev judges unclear messages, matches by meaning and settles close calls at the DM line; Claude or ChatGPT writes rule drafts and summaries. Redacted text only (max 1,000 chars); rules stay in charge and AI never decides channel access.'
                : 'Unavailable: no AI key is configured on this bot host (set TYPESAFE_API_KEY, ANTHROPIC_API_KEY or OPENAI_API_KEY in bot/.env), or AI is switched off (ATTENTION_DECISION_MODEL=none and ATTENTION_WRITER_MODEL=none).'
            }
            checked={allowModel}
            disabled={!ws.modelAvailable}
            onChange={(next) => {
              setAllowModel(next);
              if (!next) setConfirmModelNotice(false);
            }}
          />
        </div>

        <div className="stack-sm" aria-label="Extra message sources">
          <strong>Extra message sources</strong>
          <span className="subtle">
            Off until you turn them on. Each is read only where the bot reads messages, and kept, redacted and purged like
            message text.
          </span>
          <SwitchRow
            label="Embed text"
            description="Title, description, fields and footer of rich embeds, e.g. alerts that allowed monitoring webhooks post as embeds. Link previews are never read."
            checked={sources.embeds}
            onChange={(next) => setSources({ ...sources, embeds: next })}
          />
          <SwitchRow
            label="Attachment file names"
            description="Only the file names (e.g. redis-postmortem.pdf), never the files' contents."
            checked={sources.attachmentNames}
            onChange={(next) => setSources({ ...sources, attachmentNames: next })}
          />
          <SwitchRow
            label="Forum post tags"
            description="The tags applied to a forum post (e.g. Bug, Urgent), read along with its messages."
            checked={sources.forumTags}
            onChange={(next) => setSources({ ...sources, forumTags: next })}
          />
          <SwitchRow
            label="Scheduled events"
            description="An event in a voice or stage channel being created, moved or cancelled becomes an item for members who follow meetings or events and can see that channel. External events (no channel) are skipped."
            checked={sources.scheduledEvents}
            onChange={(next) => setSources({ ...sources, scheduledEvents: next })}
          />
          <SwitchRow
            label="Age-restricted (NSFW) channels"
            description="Off: the bot doesn't read them at all. On: it reads them, but only members who also turned age-restricted channels on for themselves hear about them (Discord's age gate is per person)."
            checked={sources.ageRestricted}
            onChange={(next) => setSources({ ...sources, ageRestricted: next })}
          />
        </div>

        {allowModel && (
          <div className="banner banner-warning" style={{ flexDirection: 'column', gap: 10 }}>
            <div className="row">
              <Lock size={16} />
              <strong>AI Data-Transfer Confirmation Required</strong>
            </div>
            <p style={{ whiteSpace: 'pre-line', fontSize: 13.5 }}>{ws.modelNotice}</p>
            <label className="row" style={{ cursor: 'pointer', fontSize: 14 }}>
              <input
                type="checkbox"
                checked={confirmModelNotice}
                onChange={(e) => setConfirmModelNotice(e.target.checked)}
              />
              <span>I have read the data-transfer notice and confirm enabling AI classification for this server.</span>
            </label>
          </div>
        )}

        <div className="grid-2">
          <div className="field">
            <label htmlFor="ttl-hours">Encrypted Message Text TTL (0–72 hours)</label>
            <input
              id="ttl-hours"
              type="number"
              min={0}
              max={72}
              className="input"
              value={contentTtlHours}
              onChange={(e) => setContentTtlHours(Number(e.target.value))}
            />
            <span className="subtle">How long encrypted message previews remain before automatic purge.</span>
          </div>

          <div className="field">
            <label htmlFor="retention-days">Removed-Server Retention (0–365 days)</label>
            <input
              id="retention-days"
              type="number"
              min={0}
              max={365}
              className="input"
              value={retentionDays}
              onChange={(e) => setRetentionDays(Number(e.target.value))}
            />
            <span className="subtle">Days before all data is purged if the bot is removed from this server.</span>
          </div>
        </div>
      </section>

      <section className="card stack-md">
        <div className="stack-sm" style={{ gap: 4 }}>
          <h2>Channel Reading Scope</h2>
          <p className="subtle">
            Choose whether the bot reads every accessible channel (with an optional skip list) or only an
            explicitly approved channel list.
          </p>
        </div>

        <div className="grid-2">
          <OptionCard selected={allChannels} onClick={() => setAllChannels(true)}>
            <strong>Read All Channels</strong>
            <p className="subtle" style={{ marginTop: 4 }}>
              Monitor every channel the bot can see, optionally excluding private channels and a skip list (up to 25).
            </p>
          </OptionCard>

          <OptionCard selected={!allChannels} onClick={() => setAllChannels(false)}>
            <strong>Selected Channels Only</strong>
            <p className="subtle" style={{ marginTop: 4 }}>
              Monitor only the specific channels you include below (up to 25 channels).
            </p>
          </OptionCard>
        </div>

        {allChannels && (
          <SwitchRow
            label="Exclude Private Channels"
            description="Skip channels where @everyone cannot View Channel. Even when allowed, members only hear about channels they can see."
            checked={excludePrivate}
            onChange={setExcludePrivate}
          />
        )}

        <div className="row-between">
          <input
            type="search"
            aria-label="Filter server channels"
            className="input"
            style={{ maxWidth: 340 }}
            placeholder="Filter channels…"
            value={channelFilter}
            onChange={(e) => setChannelFilter(e.target.value)}
          />
          <span className="subtle">
            {allChannels
              ? `Skipped channels: ${excludedChannelIds.length} / 25`
              : `Included channels: ${includedChannelIds.length} / 25`}
          </span>
        </div>

        <div className="stack-sm">
          {filteredChannels.map((ch) => {
            const selected = allChannels
              ? excludedChannelIds.includes(ch.id)
              : includedChannelIds.includes(ch.id);
            const disabled = !allChannels && !ch.botHasAccess && !selected;

            return (
              <div key={ch.id} className="card-subtle row-between">
                <ChannelLabel channel={ch} />

                <button
                  type="button"
                  disabled={disabled}
                  className={`btn btn-sm ${
                    selected ? (allChannels ? 'btn-danger' : 'btn-primary') : ''
                  }`}
                  onClick={() => {
                    if (allChannels) {
                      setExcludedChannelIds((prev) => toggle(prev, ch.id));
                    } else {
                      setIncludedChannelIds((prev) => toggle(prev, ch.id));
                    }
                  }}
                >
                  {selected && <Check size={13} />}
                  {allChannels
                    ? selected
                      ? 'Skipped'
                      : 'Skip Channel'
                    : selected
                    ? 'Included'
                    : 'Include Channel'}
                </button>
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}
