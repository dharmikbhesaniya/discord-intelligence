import { useEffect, useState } from 'react';
import { AlertTriangle, ArrowLeft, ExternalLink, Inbox, RefreshCw } from 'lucide-react';
import { api } from '../api';
import type { EverywhereFilter, EverywhereResponse } from '../types';
import { formatRelativeTime, SwitchRow } from './Ui';

/**
 * DEV-25: one inbox across every server the member opted in to. Each item was checked on the server exactly as in that
 * server's own inbox; servers the member can't use any more are listed, without their items.
 */
export function AllServersInbox({
  onNavigate,
  onNotify,
}: {
  onNavigate: (path: string) => void;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
}) {
  const [filter, setFilter] = useState<EverywhereFilter>({ server: '', kind: '', outcome: '', days: 7, q: '', topic: '', saved: false });
  const [words, setWords] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<EverywhereResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [openWhy, setOpenWhy] = useState<Record<string, boolean>>({});

  async function load(f: EverywhereFilter, p: number) {
    setLoading(true);
    try {
      setData(await api.everywhere(f, p));
      setPage(p);
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Could not load your inbox.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load(filter, 0);
  }, [filter]);

  async function toggleCombine(next: boolean) {
    setBusy(true);
    try {
      const res = await api.savePreferences(next);
      setData((d) => (d ? { ...d, combineDigests: res.combineDigests } : d));
      onNotify('success', res.combineDigests ? 'Your digests will arrive as one DM.' : 'Each server sends its own digest again.');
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
            <Inbox size={22} /> All servers inbox
          </h1>
          <p className="muted">
            Your items from every server you opted in to, newest first (last {filter.days} days). Each server's own rules
            and your access there are checked for every item.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void load(filter, page)} disabled={loading}>
          <RefreshCw size={15} /> Refresh
        </button>
      </div>

      <section className="card stack-md" aria-label="Filters">
        <form className="row" role="search" onSubmit={(e) => {
          e.preventDefault();
          setFilter({ ...filter, q: words });
        }}>
          <input className="input" type="search" aria-label="Search your items" placeholder="Search the text of your items (at least 2 characters)"
            value={words} onChange={(e) => setWords(e.target.value)} maxLength={100} />
          <button type="submit" className="btn">Search</button>
          {filter.q && (
            <button type="button" className="btn" onClick={() => { setWords(''); setFilter({ ...filter, q: '' }); }}>Clear</button>
          )}
          <label className="row" style={{ gap: 6 }}>
            <input type="checkbox" checked={filter.saved} onChange={(e) => setFilter({ ...filter, saved: e.target.checked })} />
            Saved only
          </label>
        </form>
        <span className="subtle">
          Searches only items you can still open, and only text the bot still keeps (each server sets how long). Saved items are kept
          past the 7 days for as long as their message is.
        </span>
        <div className="grid-2">
          <div className="field">
            <label htmlFor="all-server">Server</label>
            <select id="all-server" className="input" value={filter.server}
              onChange={(e) => setFilter({ ...filter, server: e.target.value })}>
              <option value="">All servers</option>
              {(data?.servers ?? []).map((s) => (
                <option key={s.guildId} value={s.guildId}>{s.name}</option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="all-kind">Kind of message</label>
            <select id="all-kind" className="input" value={filter.kind}
              onChange={(e) => setFilter({ ...filter, kind: e.target.value })}>
              <option value="">All kinds</option>
              {(data?.kinds ?? []).map((k) => (
                <option key={k.id} value={k.id}>{k.label}</option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="all-outcome">What happened</label>
            <select id="all-outcome" className="input" value={filter.outcome}
              onChange={(e) => setFilter({ ...filter, outcome: e.target.value })}>
              <option value="">Everything</option>
              <option value="IMMEDIATE">Sent as a DM</option>
              <option value="DIGEST">In a digest</option>
              <option value="INBOX">Inbox only</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="all-topic">Topic</label>
            <input id="all-topic" className="input" placeholder="e.g. redis" value={filter.topic}
              onChange={(e) => setFilter({ ...filter, topic: e.target.value })} />
          </div>
          <div className="field">
            <label htmlFor="all-days">Since</label>
            <select id="all-days" className="input" value={filter.days}
              onChange={(e) => setFilter({ ...filter, days: Number(e.target.value) })}>
              <option value={1}>Last day</option>
              <option value={3}>Last 3 days</option>
              <option value={7}>Last 7 days</option>
            </select>
          </div>
        </div>
      </section>

      <section className="card stack-md">
        <SwitchRow
          label="Combine my digests"
          description="One daily DM for all your servers, at the earliest digest time you set, with a heading per server. Off: each server sends its own digest."
          checked={Boolean(data?.combineDigests)}
          disabled={busy || !data}
          onChange={(next) => void toggleCombine(next)}
        />
      </section>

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

      <section className="stack-md" aria-live="polite" aria-busy={loading}>
        {loading && !data && <div className="card">Loading your inbox…</div>}
        {data && data.items.length === 0 && <div className="card">Nothing here for these filters.</div>}
        {data?.items.map(({ guildId, guildName, messageId, item, saved }) => {
          const why = Boolean(openWhy[item.decisionId]);
          return (
            <article key={item.decisionId} className="card-subtle stack-sm">
              <div className="row-between">
                <div className="row">
                  <span className="badge badge-accent">{guildName}</span>
                  <span className="badge">{item.eventType}</span>
                  <span className="badge">{item.outcome}</span>
                  <span className="subtle">#{item.channelName}</span>
                </div>
                <span className="subtle">{formatRelativeTime(item.createdAt)}</span>
              </div>
              <p style={{ fontSize: 14.5 }}>
                {item.text ?? <span className="subtle">(Message preview expired per server retention policy.)</span>}
              </p>
              <div className="row">
                <a href={item.jumpUrl} target="_blank" rel="noopener noreferrer" className="btn btn-sm">
                  Open in Discord <ExternalLink size={13} />
                </a>
                <button type="button" className="btn btn-sm" aria-expanded={why}
                  onClick={() => setOpenWhy((p) => ({ ...p, [item.decisionId]: !why }))}>
                  {why ? 'Hide Why' : 'Why am I seeing this?'}
                </button>
                <button type="button" className="btn btn-sm" aria-pressed={saved} disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    try {
                      await api.setSaved(guildId, messageId, !saved);
                      await load(filter, page);
                    } catch (err) {
                      onNotify('error', err instanceof Error ? err.message : 'Could not save.');
                    } finally {
                      setBusy(false);
                    }
                  }}>
                  {saved ? '★ Saved' : '☆ Save'}
                </button>
                <button type="button" className="btn btn-sm" onClick={() => onNavigate(`/servers/${guildId}/member`)}>
                  This server's settings
                </button>
              </div>
              {why && (
                <div className="banner banner-info" style={{ flexDirection: 'column', gap: 6 }}>
                  <strong>Explanation</strong>
                  <span style={{ whiteSpace: 'pre-wrap' }}>{item.explanation}</span>
                </div>
              )}
            </article>
          );
        })}
        {data && (data.hasMore || page > 0) && (
          <div className="row">
            <button type="button" className="btn" disabled={page === 0 || loading} onClick={() => void load(filter, page - 1)}>
              ◀ Newer
            </button>
            <button type="button" className="btn" disabled={!data.hasMore || loading} onClick={() => void load(filter, page + 1)}>
              Older ▶
            </button>
          </div>
        )}
      </section>
    </div>
  );
}
