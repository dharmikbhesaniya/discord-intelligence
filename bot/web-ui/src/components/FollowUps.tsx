import { useEffect, useState } from 'react';
import { AlertTriangle, ArrowLeft, Check, ExternalLink, ListChecks, RefreshCw, RotateCcw, X } from 'lucide-react';
import { api } from '../api';
import type { FollowUp, FollowUpsResponse } from '../types';
import { formatRelativeTime } from './Ui';

const KIND_LABEL: Record<FollowUp['kinds'][number], string> = {
  ASKS_YOU: 'Asks you',
  DEADLINE: 'Deadline',
  ACTION: 'Action item',
  CHANGE: 'Changed',
};

/**
 * DEV-26: follow-ups (requests that @mention you, stated deadlines, action items) and timelines of incidents you were alerted
 * about, across your servers. Only what the messages say; Done and Dismiss are your own marks, the bot never acts for you.
 */
export function FollowUps({
  onNavigate,
  onNotify,
}: {
  onNavigate: (path: string) => void;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
}) {
  const [showClosed, setShowClosed] = useState(false);
  const [data, setData] = useState<FollowUpsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [remindAt, setRemindAt] = useState<Record<string, string>>({});

  async function load(all: boolean) {
    setLoading(true);
    try {
      setData(await api.followUps(all));
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Could not load your follow-ups.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load(showClosed);
  }, [showClosed]);

  async function mark(f: FollowUp, state: FollowUp['state']) {
    setBusy(true);
    try {
      await api.setFollowUpState(f.guildId, f.messageId, state);
      onNotify('success', state === 'DONE' ? 'Marked done.' : state === 'DISMISSED' ? 'Dismissed.' : 'Reopened.');
      await load(showClosed);
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Could not save.');
    } finally {
      setBusy(false);
    }
  }

  async function remind(f: FollowUp, at: string | null) {
    setBusy(true);
    try {
      if (at) {
        await api.setReminder(f.guildId, f.messageId, at);
        onNotify('success', 'I will remind you then (in your time zone for that server).');
      } else {
        await api.cancelReminder(f.guildId, f.messageId);
        onNotify('info', 'Reminder cancelled.');
      }
      await load(showClosed);
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Could not save.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="stack-lg">
      <div className="row-between">
        <div className="stack-sm" style={{ gap: 4 }}>
          <button type="button" className="btn btn-sm" onClick={() => onNavigate('/servers')}>
            <ArrowLeft size={14} /> Servers
          </button>
          <h1>
            <ListChecks size={22} /> Follow-ups
          </h1>
          <p className="muted">
            From the last 14 days, across your servers: requests that @mention you, stated deadlines and action items.
            Everything marked “as written” is copied from the message; nothing is guessed, and only you mark things done.
          </p>
        </div>
        <div className="row">
          <label className="row" style={{ gap: 6 }}>
            <input type="checkbox" checked={showClosed} onChange={(e) => setShowClosed(e.target.checked)} />
            Show done and dismissed
          </label>
          <button type="button" className="btn" onClick={() => void load(showClosed)} disabled={loading}>
            <RefreshCw size={15} /> Refresh
          </button>
        </div>
      </div>

      {data && data.unavailable.length > 0 && (
        <div className="banner banner-warning" role="status">
          <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
          <div className="stack-sm">
            {data.unavailable.map((u) => (
              <div key={u.guildId}>
                <strong>{u.guildName}:</strong> {u.message}
              </div>
            ))}
          </div>
        </div>
      )}

      <section className="stack-md" aria-live="polite" aria-busy={loading} aria-label="Follow-ups">
        {loading && !data && <div className="card">Loading your follow-ups…</div>}
        {data && data.items.length === 0 && <div className="card">Nothing to follow up on.</div>}
        {data?.items.map((f) => (
          <article key={`${f.guildId}-${f.messageId}`} className="card-subtle stack-sm">
            <div className="row-between">
              <div className="row">
                <span className="badge badge-accent">{f.guildName}</span>
                {f.kinds.map((k) => (
                  <span key={k} className="badge">{KIND_LABEL[k]}</span>
                ))}
                {f.state !== 'OPEN' && <span className="badge">{f.state === 'DONE' ? 'Done' : 'Dismissed'}</span>}
                <span className="subtle">#{f.channelName}</span>
              </div>
              <span className="subtle">{formatRelativeTime(f.createdAt)}</span>
            </div>
            <p style={{ fontSize: 14.5 }}>
              {f.text ?? <span className="subtle">(Message preview expired per server retention policy.)</span>}
            </p>
            <ul className="stack-sm" style={{ margin: 0, paddingLeft: 18 }}>
              {f.evidence.map((e) => (
                <li key={e} className="subtle">{e}</li>
              ))}
            </ul>
            <div className="row">
              <a href={f.jumpUrl} target="_blank" rel="noopener noreferrer" className="btn btn-sm">
                Open in Discord <ExternalLink size={13} />
              </a>
              {f.reminderAt ? (
                <>
                  <span className="subtle">Reminder: {new Date(f.reminderAt).toLocaleString()}</span>
                  <button type="button" className="btn btn-sm" disabled={busy} onClick={() => void remind(f, null)}>
                    Cancel reminder
                  </button>
                </>
              ) : (
                <>
                  <input type="datetime-local" className="input" aria-label="Remind me at (your time zone for this server)"
                    value={remindAt[f.messageId] ?? ''} onChange={(e) => setRemindAt((p) => ({ ...p, [f.messageId]: e.target.value }))} />
                  <button type="button" className="btn btn-sm" disabled={busy || !remindAt[f.messageId]}
                    onClick={() => void remind(f, remindAt[f.messageId])}>
                    Remind me
                  </button>
                </>
              )}
              {f.state === 'OPEN' ? (
                <>
                  <button type="button" className="btn btn-sm" disabled={busy} onClick={() => void mark(f, 'DONE')}>
                    <Check size={13} /> Done
                  </button>
                  <button type="button" className="btn btn-sm" disabled={busy} onClick={() => void mark(f, 'DISMISSED')}>
                    <X size={13} /> Dismiss
                  </button>
                </>
              ) : (
                <button type="button" className="btn btn-sm" disabled={busy} onClick={() => void mark(f, 'OPEN')}>
                  <RotateCcw size={13} /> Reopen
                </button>
              )}
            </div>
          </article>
        ))}
      </section>

      <section className="stack-md" aria-label="Incident timelines">
        <h2>Incidents you were alerted about</h2>
        {data && data.incidents.length === 0 && <div className="card">No incidents in the last 14 days.</div>}
        {data?.incidents.map((t, n) => (
          <article key={`${t.guildId}-${n}`} className="card-subtle stack-sm">
            <div className="row">
              <span className="badge badge-accent">{t.guildName}</span>
              <span className="badge">{t.eventType}</span>
              <span className="badge">{t.state === 'RESOLVED' ? 'Fixed' : 'Open'}</span>
              {t.confirmedBy && <span className="subtle">confirmed by {t.confirmedBy} people</span>}
            </div>
            <ol className="stack-sm" style={{ margin: 0, paddingLeft: 18 }}>
              {t.entries.map((e, i) => (
                <li key={i}>
                  <strong>{e.label}</strong> · <span className="subtle">{formatRelativeTime(e.at)} · #{e.channelName}</span>
                  <div>
                    {e.text ?? <span className="subtle">(text no longer stored)</span>}{' '}
                    <a href={e.jumpUrl} target="_blank" rel="noopener noreferrer">open</a>
                  </div>
                </li>
              ))}
            </ol>
          </article>
        ))}
      </section>
    </div>
  );
}
