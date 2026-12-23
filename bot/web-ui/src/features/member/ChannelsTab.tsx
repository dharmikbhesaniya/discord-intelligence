import { Check, Plus, Trash2 } from 'lucide-react';
import { api } from '../../api';
import { ChannelLabel } from '../../shared/ChannelLabel';
import { toggle } from '../../shared/lists';
import type { MemberTabProps } from './useMemberWorkspace';

/** Important and ignored channels, and the message kinds the member follows. */
export function ChannelsTab({ m, ws, guildId, onNotify }: MemberTabProps) {
  const {
    busy, seen, highChannels, setHighChannels, ignoredChannels, setIgnoredChannels, channelFilter,
    setChannelFilter, eventTypes, setEventTypes, customKinds, followedKinds, setFollowedKinds, kindName,
    setKindName, kindWords, setKindWords, loadWorkspace, filteredChannels, applyKinds, handleAction,
  } = m;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 3 }}>
            <h2>Visible Channels</h2>
            <p className="subtle">
              Only channels you can currently view in Discord are listed. Mark important channels or ignore
              noisy ones (max 25 per list).
            </p>
          </div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={() =>
              handleAction(async () => {
                const updated = await api.saveChannels(guildId, highChannels, ignoredChannels, seen.current.profile ?? undefined);
                seen.current.profile = updated;
                setHighChannels(updated.highChannelIds);
                setIgnoredChannels(updated.ignoredChannelIds);
                onNotify('success', 'Channel preferences saved.');
              })
            }
          >
            Save Channels
          </button>
        </div>

        <input
          type="search"
          aria-label="Filter visible channels"
          className="input"
          style={{ maxWidth: 340 }}
          placeholder="Filter channels…"
          value={channelFilter}
          onChange={(e) => setChannelFilter(e.target.value)}
        />

        <div className="stack-sm">
          {filteredChannels.length === 0 ? (
            <p className="subtle">No visible channels match your filter.</p>
          ) : (
            filteredChannels.map((ch) => {
              const isHigh = highChannels.includes(ch.id);
              const isIgnore = ignoredChannels.includes(ch.id);
              return (
                <div key={ch.id} className="card-subtle row-between">
                  <ChannelLabel channel={ch} />
                  <div className="segmented">
                    <button
                      type="button"
                      className={!isHigh && !isIgnore ? 'active' : ''}
                      onClick={() => {
                        setHighChannels((p) => p.filter((x) => x !== ch.id));
                        setIgnoredChannels((p) => p.filter((x) => x !== ch.id));
                      }}
                    >
                      Normal
                    </button>
                    <button
                      type="button"
                      className={isHigh ? 'active-good' : ''}
                      onClick={() => {
                        setIgnoredChannels((p) => p.filter((x) => x !== ch.id));
                        setHighChannels((p) => (p.includes(ch.id) ? p : [...p, ch.id]));
                      }}
                    >
                      Important
                    </button>
                    <button
                      type="button"
                      className={isIgnore ? 'active-warn' : ''}
                      onClick={() => {
                        setHighChannels((p) => p.filter((x) => x !== ch.id));
                        setIgnoredChannels((p) => (p.includes(ch.id) ? p : [...p, ch.id]));
                      }}
                    >
                      Ignore
                    </button>
                  </div>
                </div>
              );
            })
          )}
        </div>
      </section>

      <section className="card stack-md">
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 3 }}>
            <h2>Message Kinds</h2>
            <p className="subtle">Select the message categories you want Attention Bot to prioritize.</p>
          </div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={() =>
              handleAction(async () => {
                const updated = await api.saveEvents(guildId, eventTypes, followedKinds, seen.current.profile ?? undefined);
                applyKinds(updated);
                onNotify('success', 'Message kinds saved.');
              })
            }
          >
            Save Message Kinds
          </button>
        </div>

        <div className="chip-grid">
          {ws.eventTypeOptions.map((opt) => {
            const active = eventTypes.includes(opt.id);
            return (
              <button
                key={opt.id}
                type="button"
                className={`chip ${active ? 'chip-watch' : ''}`}
                aria-pressed={active}
                onClick={() =>
                  setEventTypes((prev) => toggle(prev, opt.id))
                }
              >
                {active && <Check size={13} />}
                <span>{opt.label}</span>
              </button>
            );
          })}
          {customKinds.map((kind) => {
            const active = followedKinds.includes(kind.id);
            return (
              <span key={kind.id} className="chip-group" title={kind.phrases.join(', ')}>
                <button
                  type="button"
                  className={`chip chip-own ${active ? 'chip-watch' : ''}`}
                  aria-pressed={active}
                  onClick={() =>
                    setFollowedKinds((prev) => toggle(prev, kind.id))
                  }
                >
                  {active && <Check size={13} />}
                  <span>{kind.name}</span>
                </button>
                <button
                  type="button"
                  className="chip-remove"
                  aria-label={`Remove ${kind.name}`}
                  disabled={busy}
                  onClick={() =>
                    handleAction(async () => {
                      const updated = await api.removeCustomKind(guildId, kind.id);
                      applyKinds(updated);
                      onNotify('success', `Removed “${kind.name}”.`);
                    })
                  }
                >
                  <Trash2 size={12} />
                </button>
                <button
                  type="button"
                  className="chip-remove"
                  aria-label={ws.snoozedUntil[kind.id] ? `Resume ${kind.name}` : `Snooze ${kind.name} for a week`}
                  title={ws.snoozedUntil[kind.id] ? 'Snoozed — click to resume' : 'Snooze for a week'}
                  disabled={busy}
                  onClick={() =>
                    handleAction(async () => {
                      await api.snoozeRule(guildId, kind.id, ws.snoozedUntil[kind.id] ? 'resume' : '1w');
                      onNotify('success', ws.snoozedUntil[kind.id] ? `“${kind.name}” matches again.` : `“${kind.name}” snoozed for a week.`);
                      await loadWorkspace();
                    })
                  }
                >
                  {ws.snoozedUntil[kind.id] ? '▶' : 'zZ'}
                </button>
              </span>
            );
          })}
        </div>

        {(() => {
          const have = new Set(customKinds.map((k) => k.name.toLowerCase()));
          const presets = (ws?.kindPresets ?? []).filter((p) => !have.has(p.name.toLowerCase()));
          return presets.length > 0 && customKinds.length < 10 ? (
            <div className="stack-sm">
              <p className="subtle">
                Ready-made kinds: add one in a click (you can untick or remove it later). Only you get it.
              </p>
              <div className="chip-grid">
                {presets.map((p) => (
                  <button
                    key={p.key}
                    type="button"
                    className="chip"
                    title={p.words.join(', ')}
                    disabled={busy}
                    onClick={() =>
                      handleAction(async () => {
                        const updated = await api.addPresetKind(guildId, p.key);
                        applyKinds(updated);
                        onNotify('success', `Added “${p.name}”. You follow it now.`);
                      })
                    }
                  >
                    <Plus size={12} /> {p.name}
                  </button>
                ))}
              </div>
            </div>
          ) : null;
        })()}

        <div className="stack-sm">
          <p className="subtle">
            Missing a kind? Add your own: a name and the words that mean it. A message with one of the words
            counts like a kind you follow, and its urgency decides between a DM, the digest or the inbox.
          </p>
          <div className="row">
            <input
              type="text"
              aria-label="Name of your own message kind"
              className="input"
              style={{ flex: '1 1 180px' }}
              maxLength={40}
              placeholder="Name, e.g. Customer complaints"
              value={kindName}
              onChange={(e) => setKindName(e.target.value)}
            />
            <input
              type="text"
              aria-label="Words that mean this kind"
              className="input"
              style={{ flex: '2 1 260px' }}
              placeholder="Words, e.g. refund, chargeback, angry customer"
              value={kindWords}
              onChange={(e) => setKindWords(e.target.value)}
            />
            <button
              type="button"
              className="btn btn-ghost"
              disabled={busy || !kindName.trim() || !kindWords.trim() || customKinds.length >= 10}
              onClick={() =>
                handleAction(async () => {
                  const updated = await api.addCustomKind(guildId, kindName.trim(), kindWords.trim());
                  applyKinds(updated);
                  onNotify('success', `Added “${kindName.trim()}”. You follow it now.`);
                  setKindName('');
                  setKindWords('');
                })
              }
            >
              <Plus size={15} /> Add Kind
            </button>
          </div>
        </div>
      </section>
    </div>
  );
}
