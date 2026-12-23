import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowLeft,
  Check,
  FileText,
  Hash,
  Lock,
  Plus,
  Share2,
  Shield,
  Sliders,
  Tag,
  Trash2,
} from 'lucide-react';
import { api, ApiError } from '../api';
import type { AdminWorkspace as AdminWs, MessageSources } from '../types';
import { formatDuration, formatRelativeTime, ServerAvatar, SwitchRow } from './Ui';

type AdminTab = 'policy' | 'topics' | 'sharing' | 'audit';

export function AdminWorkspace({
  guildId,
  onNavigate,
  onNotify,
  onServersChanged,
}: {
  guildId: string;
  onNavigate: (path: string) => void;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
  onServersChanged: () => void;
}) {
  const [ws, setWs] = useState<AdminWs | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tab, setTab] = useState<AdminTab>('policy');
  const [busy, setBusy] = useState(false);

  // Policy draft state
  const [intelligenceEnabled, setIntelligenceEnabled] = useState(false);
  const [allowDm, setAllowDm] = useState(true);
  const [allowModel, setAllowModel] = useState(false);
  const [confirmModelNotice, setConfirmModelNotice] = useState(false);
  const [allChannels, setAllChannels] = useState(false);
  const [excludePrivate, setExcludePrivate] = useState(true);
  const [retentionDays, setRetentionDays] = useState(30);
  const [contentTtlHours, setContentTtlHours] = useState(24);
  const [includedChannelIds, setIncludedChannelIds] = useState<string[]>([]);
  const [excludedChannelIds, setExcludedChannelIds] = useState<string[]>([]);
  const [sources, setSources] = useState<MessageSources>({ embeds: false, attachmentNames: false, forumTags: false, scheduledEvents: false, ageRestricted: false });
  const [channelFilter, setChannelFilter] = useState('');

  // Server topics form
  const [topicName, setTopicName] = useState('');
  const [topicWords, setTopicWords] = useState('');

  // Sharing form
  const [shareChannelId, setShareChannelId] = useState('');
  const [shareRoleId, setShareRoleId] = useState('');

  async function loadWorkspace() {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await api.adminWorkspace(guildId);
      setWs(data);
      syncPolicy(data);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : 'Failed to load server settings.');
    } finally {
      setLoading(false);
    }
  }

  function syncPolicy(data: AdminWs) {
    setIntelligenceEnabled(data.policy.intelligenceEnabled);
    setAllowDm(data.policy.allowDm);
    setAllowModel(data.policy.allowModel);
    setConfirmModelNotice(data.policy.allowModel);
    setAllChannels(data.policy.allChannels);
    setExcludePrivate(data.policy.excludePrivate);
    setRetentionDays(data.policy.retentionDays);
    setContentTtlHours(data.policy.contentTtlHours);
    setIncludedChannelIds(data.policy.includedChannelIds);
    setExcludedChannelIds(data.policy.excludedChannelIds);
    setSources(data.policy.sources);
    if (!shareChannelId && data.channels.length > 0) {
      setShareChannelId(data.channels[0].id);
    }
    if (!shareRoleId && data.roles.length > 0) {
      setShareRoleId(data.roles[0].id);
    }
  }

  useEffect(() => {
    void loadWorkspace();
    setTab('policy');
  }, [guildId]);

  const filteredChannels = useMemo(() => {
    if (!ws) return [];
    const q = channelFilter.trim().toLowerCase();
    return ws.channels.filter((c) => c.name.toLowerCase().includes(q));
  }, [ws, channelFilter]);

  const slugPreview = useMemo(
    () => topicName.trim().toLowerCase().replace(/\s+/g, '-'),
    [topicName]
  );

  async function runAction(fn: () => Promise<void>) {
    setBusy(true);
    try {
      await fn();
    } catch (err) {
      if (err instanceof ApiError && err.code === 'CONFLICT') {
        onNotify('warning', `${err.message} Reloaded latest server settings.`);
        await loadWorkspace();
      } else {
        onNotify('error', err instanceof Error ? err.message : 'Operation failed.');
      }
    } finally {
      setBusy(false);
    }
  }

  if (loading) {
    return <div className="card">Loading server owner settings…</div>;
  }

  if (loadError || !ws) {
    return (
      <div className="card stack-md">
        <div className="banner banner-danger">
          <AlertTriangle size={18} />
          <span>{loadError ?? 'Server settings unavailable.'}</span>
        </div>
        <div>
          <button type="button" className="btn" onClick={() => onNavigate(`/servers/${guildId}/member`)}>
            <ArrowLeft size={15} /> Go to Personal Settings
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="stack-lg">
      {/* Server Owner Header + Live Telemetry */}
      <div className="card stack-md">
        <div className="row-between">
          <div className="row">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => onNavigate('/')}>
              <ArrowLeft size={15} /> Servers
            </button>
            <ServerAvatar name={ws.guildName} />
            <div className="stack-sm" style={{ gap: 2 }}>
              <div className="row">
                <h1 style={{ fontSize: 22 }}>{ws.guildName}</h1>
                <span className="badge badge-success">
                  <Shield size={12} /> Manage Server
                </span>
                <span className="badge">Policy v{ws.policy.version}</span>
              </div>
              <span className="subtle">
                Server-wide configuration, channel scope, custom vocabulary, and role alert sharing
              </span>
            </div>
          </div>

          <button
            type="button"
            className="btn"
            onClick={() => onNavigate(`/servers/${guildId}/member`)}
          >
            <Sliders size={15} /> My Personal Alerts
          </button>
        </div>

        <div className="grid-4">
          <TelemetryCard label="Opted-In Members" value={String(ws.optedInMembers)} />
          <TelemetryCard
            label="Gateway Ping"
            value={ws.gatewayPingMs >= 0 ? `${ws.gatewayPingMs} ms` : 'Offline'}
          />
          <TelemetryCard label="Connected Servers" value={String(ws.connectedServers)} />
          <TelemetryCard label="Bot Uptime" value={formatDuration(ws.uptimeSeconds)} />
        </div>

        {ws.aiStatus && (
          <div className={`banner ${ws.aiStatus.includes('rejected') || ws.aiStatus.includes('unreachable') ? 'banner-warning' : 'banner-info'}`}>
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>AI services:</strong> {ws.aiStatus}
            </div>
          </div>
        )}

        {ws.limitedMode && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Limited mode:</strong> Message Content intent is off on this bot host. Only messages
              mentioning the bot or shared via <em>Track this</em> provide text.
            </div>
          </div>
        )}
      </div>

      {/* Tabs */}
      <div className="tabs" role="tablist">
        <AdminTabBtn active={tab === 'policy'} onClick={() => setTab('policy')} icon={<Shield size={15} />}>
          Policy &amp; Channels
        </AdminTabBtn>
        <AdminTabBtn active={tab === 'topics'} onClick={() => setTab('topics')} icon={<Tag size={15} />}>
          Server Topics ({ws.serverTopics.length})
        </AdminTabBtn>
        <AdminTabBtn active={tab === 'sharing'} onClick={() => setTab('sharing')} icon={<Share2 size={15} />}>
          Role Alert Sharing ({ws.shares.length})
        </AdminTabBtn>
        <AdminTabBtn active={tab === 'audit'} onClick={() => setTab('audit')} icon={<FileText size={15} />}>
          Audit Log
        </AdminTabBtn>
      </div>

      {/* Tab 1: Policy & Channels */}
      {tab === 'policy' && (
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
              <button
                type="button"
                className="card-subtle"
                style={{
                  textAlign: 'left',
                  cursor: 'pointer',
                  borderColor: allChannels ? 'var(--accent)' : 'var(--border)',
                  background: allChannels ? 'var(--accent-soft)' : 'var(--bg-elevated)',
                }}
                onClick={() => setAllChannels(true)}
              >
                <strong>Read All Channels</strong>
                <p className="subtle" style={{ marginTop: 4 }}>
                  Monitor every channel the bot can see, optionally excluding private channels and a skip list (up to 25).
                </p>
              </button>

              <button
                type="button"
                className="card-subtle"
                style={{
                  textAlign: 'left',
                  cursor: 'pointer',
                  borderColor: !allChannels ? 'var(--accent)' : 'var(--border)',
                  background: !allChannels ? 'var(--accent-soft)' : 'var(--bg-elevated)',
                }}
                onClick={() => setAllChannels(false)}
              >
                <strong>Selected Channels Only</strong>
                <p className="subtle" style={{ marginTop: 4 }}>
                  Monitor only the specific channels you include below (up to 25 channels).
                </p>
              </button>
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
                    <div className="row">
                      <Hash size={15} color="var(--text-subtle)" />
                      <strong>{ch.name}</strong>
                      <span className="badge">{ch.type}</span>
                      {ch.isPrivate && <span className="badge">Private</span>}
                      {!ch.botHasAccess && (
                        <span className="badge badge-warning">Bot lacks View Channel</span>
                      )}
                    </div>

                    <button
                      type="button"
                      disabled={disabled}
                      className={`btn btn-sm ${
                        selected ? (allChannels ? 'btn-danger' : 'btn-primary') : ''
                      }`}
                      onClick={() => {
                        if (allChannels) {
                          setExcludedChannelIds((prev) =>
                            prev.includes(ch.id) ? prev.filter((x) => x !== ch.id) : [...prev, ch.id]
                          );
                        } else {
                          setIncludedChannelIds((prev) =>
                            prev.includes(ch.id) ? prev.filter((x) => x !== ch.id) : [...prev, ch.id]
                          );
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
      )}

      {/* Tab 2: Server Topics */}
      {tab === 'topics' && (
        <div className="stack-lg">
          <section className="card stack-md">
            <div>
              <h2>Add or Update a Server Topic</h2>
              <p className="subtle">
                Define server-specific vocabulary (up to 25 topics, 20 terms each). Built-in topics cannot be
                overwritten: {ws.builtInTopics.join(', ')}.
              </p>
            </div>

            <div className="grid-2">
              <div className="field">
                <label htmlFor="srv-topic-name">Topic ID (2–32 chars, letters/digits/dashes)</label>
                <input
                  id="srv-topic-name"
                  className="input"
                  placeholder="e.g. qa or payments"
                  value={topicName}
                  onChange={(e) => setTopicName(e.target.value)}
                />
                {slugPreview && <span className="subtle">Normalized ID: <code>{slugPreview}</code></span>}
              </div>

              <div className="field">
                <label htmlFor="srv-topic-words">Match Terms (comma-separated)</label>
                <input
                  id="srv-topic-words"
                  className="input"
                  placeholder="e.g. staging, test env, regression"
                  value={topicWords}
                  onChange={(e) => setTopicWords(e.target.value)}
                />
              </div>
            </div>

            <div>
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy || !slugPreview}
                onClick={() =>
                  runAction(async () => {
                    const updated = await api.upsertServerTopic(guildId, slugPreview, topicWords);
                    setWs((prev) => (prev ? { ...prev, serverTopics: updated } : prev));
                    setTopicName('');
                    setTopicWords('');
                    onNotify('success', `Saved server topic “${slugPreview}”.`);
                  })
                }
              >
                <Plus size={15} /> Save Server Topic
              </button>
            </div>
          </section>

          <section className="card stack-md">
            <h2>Configured Server Topics ({ws.serverTopics.length} / 25)</h2>
            {ws.serverTopics.length === 0 ? (
              <p className="subtle">No custom server topics yet.</p>
            ) : (
              <div className="stack-sm">
                {ws.serverTopics.map((t) => (
                  <div key={t.id} className="card-subtle row-between">
                    <div className="stack-sm" style={{ gap: 2 }}>
                      <strong>{t.id}</strong>
                      <span className="subtle">Terms: {t.terms.join(', ')}</span>
                    </div>
                    <div className="row">
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={() => {
                          setTopicName(t.id);
                          setTopicWords(t.terms.join(', '));
                        }}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        disabled={busy}
                        onClick={() =>
                          runAction(async () => {
                            const updated = await api.removeServerTopic(guildId, t.id);
                            setWs((prev) => (prev ? { ...prev, serverTopics: updated } : prev));
                            onNotify('info', `Removed topic “${t.id}”.`);
                          })
                        }
                      >
                        <Trash2 size={14} /> Remove
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {/* Tab 3: Role Alert Sharing */}
      {tab === 'sharing' && (
        <div className="stack-lg">
          <section className="card stack-md">
            <div>
              <h2>Share Urgent Alerts with a Role</h2>
              <p className="subtle">
                Allows opted-in members with a specific role to receive urgent-only summaries (no message text, no
                jump link) when an outage or security alert occurs in a restricted channel. Sharing with @everyone is
                blocked.
              </p>
            </div>

            <div className="grid-2">
              <div className="field">
                <label htmlFor="share-channel">Source Channel</label>
                <select
                  id="share-channel"
                  className="select"
                  value={shareChannelId}
                  onChange={(e) => setShareChannelId(e.target.value)}
                >
                  {ws.channels.map((ch) => (
                    <option key={ch.id} value={ch.id}>
                      #{ch.name} {ch.isPrivate ? '(Private)' : ''}
                    </option>
                  ))}
                </select>
              </div>

              <div className="field">
                <label htmlFor="share-role">Target Role</label>
                <select
                  id="share-role"
                  className="select"
                  value={shareRoleId}
                  onChange={(e) => setShareRoleId(e.target.value)}
                >
                  {ws.roles.map((r) => (
                    <option key={r.id} value={r.id}>
                      @{r.name}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div>
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy || !shareChannelId || !shareRoleId || ws.shares.length >= 25}
                onClick={() =>
                  runAction(async () => {
                    const updated = await api.addShare(guildId, shareChannelId, shareRoleId);
                    setWs((prev) => (prev ? { ...prev, shares: updated } : prev));
                    onNotify('success', 'Urgent alert sharing rule added.');
                  })
                }
              >
                <Plus size={15} /> Add Sharing Rule
              </button>
            </div>
          </section>

          <section className="card stack-md">
            <h2>Active Sharing Rules ({ws.shares.length} / 25)</h2>
            {ws.shares.length === 0 ? (
              <p className="subtle">No role alert sharing rules configured.</p>
            ) : (
              <div className="stack-sm">
                {ws.shares.map((s) => (
                  <div key={`${s.channelId}-${s.roleId}`} className="card-subtle row-between">
                    <div className="row">
                      <span className="badge">#{s.channelName}</span>
                      <span className="subtle">urgent summaries →</span>
                      <span className="badge badge-accent">@{s.roleName}</span>
                    </div>
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      disabled={busy}
                      onClick={() =>
                        runAction(async () => {
                          const updated = await api.removeShare(guildId, s.channelId, s.roleId);
                          setWs((prev) => (prev ? { ...prev, shares: updated } : prev));
                          onNotify('info', 'Sharing rule removed.');
                        })
                      }
                    >
                      <Trash2 size={14} /> Remove
                    </button>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {/* Tab 4: Audit Log */}
      {tab === 'audit' && (
        <section className="card stack-md">
          <div className="row">
            <Activity size={18} color="#8ea1ff" />
            <div>
              <h2>Configuration Audit Log (Latest 25)</h2>
              <p className="subtle">Records configuration actions with IDs and counts only; message text is never logged.</p>
            </div>
          </div>

          {ws.auditLog.length === 0 ? (
            <p className="subtle">No audit entries recorded yet.</p>
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Time</th>
                    <th>Action</th>
                    <th>Actor ID</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {ws.auditLog.map((entry) => (
                    <tr key={entry.id}>
                      <td style={{ whiteSpace: 'nowrap' }}>{formatRelativeTime(entry.at)}</td>
                      <td>
                        <span className="badge">{entry.action}</span>
                      </td>
                      <td className="mono">{entry.actorId}</td>
                      <td className="mono">{entry.details}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </div>
  );
}

function TelemetryCard({ label, value }: { label: string; value: string }) {
  return (
    <div className="card-subtle stack-sm" style={{ gap: 2 }}>
      <span className="subtle">{label}</span>
      <strong style={{ fontSize: 20 }}>{value}</strong>
    </div>
  );
}

function AdminTabBtn({
  active,
  onClick,
  icon,
  children,
}: {
  active: boolean;
  onClick: () => void;
  icon: React.ReactNode;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      role="tab"
      aria-selected={active}
      className={`tab ${active ? 'tab-active' : ''}`}
      onClick={onClick}
    >
      {icon}
      <span>{children}</span>
    </button>
  );
}
