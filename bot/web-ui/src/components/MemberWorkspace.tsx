import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  Bell,
  BellOff,
  Check,
  CheckCircle2,
  Clock,
  ExternalLink,
  Hash,
  Inbox,
  Lock,
  PauseCircle,
  PlayCircle,
  Plus,
  RefreshCw,
  Shield,
  Sparkles,
  Tag,
  ThumbsDown,
  ThumbsUp,
  Trash2,
  Wand2,
} from 'lucide-react';
import { api, ApiError } from '../api';
import type { CustomKind, CustomRule, FeedbackResult, InboxPageResponse, MemberProfile, MemberWorkspace as MemberWs } from '../types';
import { ConfirmModal, formatRelativeTime, ServerAvatar, SwitchRow } from './Ui';

type MemberTab = 'overview' | 'topics' | 'channels' | 'rules' | 'delivery' | 'inbox';

const COMMON_TIMEZONES = [
  'UTC',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'Europe/London',
  'Europe/Berlin',
  'Europe/Paris',
  'Asia/Kolkata',
  'Asia/Singapore',
  'Asia/Tokyo',
  'Australia/Sydney',
];

export function MemberWorkspace({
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
  const [ws, setWs] = useState<MemberWs | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tab, setTab] = useState<MemberTab>('overview');
  const [forgetOpen, setForgetOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  // DEV-24: the settings as last loaded or saved by this page, sent along so a stale page can't overwrite newer changes.
  const seen = useRef<{ profile: MemberProfile | null; enrollment: MemberWs['enrollment'] }>({ profile: null, enrollment: null });

  // Onboarding state
  const [obTopics, setObTopics] = useState<string[]>([]);
  const [obEvents, setObEvents] = useState<string[]>(['INCIDENT', 'SECURITY_ALERT', 'DIRECT_REQUEST']);
  const [obMode, setObMode] = useState('IMMEDIATE');

  // Topics & keywords state
  const [watchTopics, setWatchTopics] = useState<string[]>([]);
  const [muteTopics, setMuteTopics] = useState<string[]>([]);
  const [watchKeywordsText, setWatchKeywordsText] = useState('');
  const [alwaysKeywordsText, setAlwaysKeywordsText] = useState('');

  // Channels & events state
  const [highChannels, setHighChannels] = useState<string[]>([]);
  const [ignoredChannels, setIgnoredChannels] = useState<string[]>([]);
  const [channelFilter, setChannelFilter] = useState('');
  const [eventTypes, setEventTypes] = useState<string[]>([]);
  const [customKinds, setCustomKinds] = useState<CustomKind[]>([]);
  const [followedKinds, setFollowedKinds] = useState<string[]>([]);
  const [kindName, setKindName] = useState('');
  const [kindWords, setKindWords] = useState('');

  // Custom rules state
  const [proposalText, setProposalText] = useState('');
  const [ruleName, setRuleName] = useState('');
  const [rulePhrases, setRulePhrases] = useState('');
  const [ruleAllPhrases, setRuleAllPhrases] = useState(false);
  const [ruleTopics, setRuleTopics] = useState<string[]>([]);
  const [ruleEvents, setRuleEvents] = useState<string[]>([]);
  const [ruleChannels, setRuleChannels] = useState<string[]>([]);
  const [ruleAction, setRuleAction] = useState<'NOTIFY' | 'IMPORTANT' | 'DIGEST' | 'NEVER'>('NOTIFY');
  // DEV-28: temporary interest form
  const [tempType, setTempType] = useState<'TOPIC' | 'KEYWORD'>('KEYWORD');
  const [tempValue, setTempValue] = useState('');
  const [tempDays, setTempDays] = useState(7);

  // Notifications & schedule state
  const [deliveryMode, setDeliveryMode] = useState('IMMEDIATE');
  const [digestTime, setDigestTime] = useState('17:00');
  const [quietEnabled, setQuietEnabled] = useState(false);
  const [quietStart, setQuietStart] = useState('23:00');
  const [quietEnd, setQuietEnd] = useState('08:00');
  const [timezone, setTimezone] = useState('UTC');
  const [hourlyCap, setHourlyCap] = useState('6');
  const [alsoDmOnMention, setAlsoDmOnMention] = useState(false);
  const [ageRestrictedOptIn, setAgeRestrictedOptIn] = useState(false);

  // Inbox state
  const [inboxPage, setInboxPage] = useState(0);
  const [inboxData, setInboxData] = useState<InboxPageResponse | null>(null);
  const [inboxLoading, setInboxLoading] = useState(false);
  const [expandedWhy, setExpandedWhy] = useState<Record<string, boolean>>({});
  const [openFeedbackId, setOpenFeedbackId] = useState<string | null>(null);
  const [selectedReason, setSelectedReason] = useState<string>('NOT_RELEVANT');
  const [feedbackResults, setFeedbackResults] = useState<Record<string, FeedbackResult>>({});
  const [appliedFeedback, setAppliedFeedback] = useState<Record<string, string>>({});

  async function loadWorkspace() {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await api.memberWorkspace(guildId);
      setWs(data);
      seen.current = { profile: data.profile, enrollment: data.enrollment };
      syncFromWorkspace(data);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : 'Failed to load server workspace.');
    } finally {
      setLoading(false);
    }
  }

  function syncFromWorkspace(data: MemberWs) {
    setWatchTopics(data.profile.topics);
    setMuteTopics(data.profile.mutedTopics);
    setWatchKeywordsText(data.profile.keywords.join(', '));
    setAlwaysKeywordsText(data.profile.alwaysKeywords.join(', '));
    setHighChannels(data.profile.highChannelIds);
    setIgnoredChannels(data.profile.ignoredChannelIds);
    applyKinds(data.profile);

    if (data.enrollment) {
      setDeliveryMode(data.enrollment.deliveryMode);
      setDigestTime(data.enrollment.digestTime.slice(0, 5));
      const hasQuiet = Boolean(data.enrollment.quietStart && data.enrollment.quietEnd);
      setQuietEnabled(hasQuiet);
      setQuietStart(hasQuiet ? data.enrollment.quietStart.slice(0, 5) : '23:00');
      setQuietEnd(hasQuiet ? data.enrollment.quietEnd.slice(0, 5) : '08:00');
      setTimezone(data.enrollment.timezone || 'UTC');
      setHourlyCap(String(data.enrollment.hourlyCap || 6));
      setAlsoDmOnMention(!data.enrollment.skipNativePings);
      setAgeRestrictedOptIn(data.enrollment.ageRestrictedOptIn);
      setObTopics(data.profile.topics.length > 0 ? data.profile.topics : data.builtInTopics.slice(0, 2));
      setObEvents(
        data.profile.eventTypes.length > 0
          ? data.profile.eventTypes
          : ['INCIDENT', 'SECURITY_ALERT', 'DIRECT_REQUEST']
      );
      setObMode(data.enrollment.deliveryMode);
    } else {
      setObTopics(data.builtInTopics.slice(0, 2));
      setObMode(data.deliveryModeOptions[0]?.id ?? 'IMMEDIATE');
    }
  }

  useEffect(() => {
    void loadWorkspace();
    setInboxData(null);
    setInboxPage(0);
    setTab('overview');
  }, [guildId]);

  async function loadInbox(page: number) {
    setInboxLoading(true);
    try {
      const res = await api.inbox(guildId, page);
      setInboxPage(res.page);
      setInboxData(res);
    } catch (err) {
      onNotify('error', err instanceof Error ? err.message : 'Could not load inbox.');
    } finally {
      setInboxLoading(false);
    }
  }

  useEffect(() => {
    if (tab === 'inbox' && ws?.enrollment && ws.enrollment.consentVersion >= ws.requiredConsentVersion) {
      void loadInbox(inboxPage);
    }
  }, [tab, ws?.enrollment?.status]);

  const allTopics = useMemo(() => {
    if (!ws) return [];
    const serverMap = new Map(ws.serverTopics.map((t) => [t.id, t.terms]));
    const items = ws.builtInTopics.map((id) => ({ id, server: false, terms: [] as string[] }));
    ws.serverTopics.forEach((t) => {
      if (!ws.builtInTopics.includes(t.id)) {
        items.push({ id: t.id, server: true, terms: serverMap.get(t.id) ?? [] });
      }
    });
    return items;
  }, [ws]);

  const channelMap = useMemo(() => {
    const m = new Map<string, string>();
    ws?.visibleChannels.forEach((c) => m.set(c.id, c.name));
    return m;
  }, [ws]);

  const filteredChannels = useMemo(() => {
    if (!ws) return [];
    const q = channelFilter.trim().toLowerCase();
    return ws.visibleChannels.filter((c) => c.name.toLowerCase().includes(q));
  }, [ws, channelFilter]);

  function formatRuleDescription(rule: CustomRule): string {
    return rule.description.replace(/<#(\d+)>/g, (_, id: string) => {
      const name = channelMap.get(id);
      return name ? `#${name}` : `#${id}`;
    });
  }

  /** Built-in kinds plus the member's own kinds (and which of those they follow) from a saved profile. */
  function applyKinds(profile: MemberProfile) {
    seen.current.profile = profile;
    setEventTypes(profile.eventTypes);
    const own = profile.customKinds ?? [];
    setCustomKinds(own);
    setFollowedKinds(own.filter((k) => k.following).map((k) => k.id));
  }

  async function handleAction(fn: () => Promise<void>) {
    setBusy(true);
    try {
      await fn();
    } catch (err) {
      const msg = err instanceof ApiError || err instanceof Error ? err.message : 'Action failed.';
      onNotify('error', msg);
      if (err instanceof ApiError && err.status === 409) {
        await loadWorkspace();                                  // DEV-24: show what's current now
      }
    } finally {
      setBusy(false);
    }
  }

  if (loading) {
    return <div className="card">Loading personal settings…</div>;
  }

  if (loadError || !ws) {
    return (
      <div className="card stack-md">
        <div className="banner banner-danger">
          <AlertTriangle size={18} />
          <span>{loadError ?? 'Workspace unavailable.'}</span>
        </div>
        <div>
          <button type="button" className="btn" onClick={() => onNavigate('/')}>
            <ArrowLeft size={15} /> Back to Servers
          </button>
        </div>
      </div>
    );
  }

  const needsConsent = !ws.enrollment || ws.enrollment.consentVersion < ws.requiredConsentVersion;

  return (
    <div className="stack-lg">
      {/* Header */}
      <div className="card stack-md">
        <div className="row-between">
          <div className="row">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => onNavigate('/')}>
              <ArrowLeft size={15} /> Servers
            </button>
            <ServerAvatar name={ws.guildName} iconUrl={ws.guildIconUrl} />
            <div className="stack-sm" style={{ gap: 2 }}>
              <div className="row">
                <h1 style={{ fontSize: 22 }}>{ws.guildName}</h1>
                <span className="badge badge-accent">Personal Alert Settings</span>
              </div>
              <span className="subtle">
                {ws.visibleChannels.length} visible channels · Privacy-checked live against Discord
              </span>
            </div>
          </div>

          <div className="row">
            {ws.canManageServer && (
              <button
                type="button"
                className="btn"
                onClick={() => onNavigate(`/servers/${guildId}/admin`)}
              >
                <Shield size={15} /> Server Owner Settings
              </button>
            )}
          </div>
        </div>

        {!ws.intelligenceEnabled && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Attention Intelligence is currently paused by this server’s administrators.</strong> You can
              update your preferences here, and alerts will resume once an admin turns intelligence on.
            </div>
          </div>
        )}

        {ws.intelligenceEnabled && !ws.allowDm && (
          <div className="banner banner-info">
            <BellOff size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Direct Messages are disabled by server policy.</strong> Matches are recorded in your private
              inbox below, and DMs will not be sent.
            </div>
          </div>
        )}

        {ws.enrollment && !ws.enrollment.dmAvailable && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Discord could not deliver a DM to your account.</strong> Enable “Allow direct messages from
              server members” for this server in Discord, then click below (or run <code>/attention resume</code>).
              <div style={{ marginTop: 8 }}>
                <button
                  type="button"
                  className="btn"
                  disabled={busy}
                  onClick={() =>
                    handleAction(async () => {
                      await api.resume(guildId);
                      onNotify('success', 'DMs will be tried again.');
                      await loadWorkspace();
                    })
                  }
                >
                  I turned DMs back on
                </button>
              </div>
            </div>
          </div>
        )}

        {ws.limitedMode && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Limited mode active:</strong> This bot instance runs without the Message Content intent and
              only evaluates messages that mention the bot or are shared via <em>Apps → Track this</em>.
            </div>
          </div>
        )}
      </div>

      {/* Onboarding / Consent Gate */}
      {needsConsent ? (
        <section className="card stack-md">
          <div className="row-between">
            <div>
              <h2>
                {ws.enrollment ? 'Updated Privacy Notice — Re-confirm Opt-In' : 'Opt In to Personal Alerts'}
              </h2>
              <p className="subtle">
                Review how message processing works in {ws.guildName}, choose your starting topics, and opt in.
              </p>
            </div>
            <span className="badge">Consent v{ws.requiredConsentVersion}</span>
          </div>

          <div className="card-subtle stack-sm" style={{ whiteSpace: 'pre-line', fontSize: 14 }}>
            <div className="row">
              <Lock size={16} color="#8ea1ff" />
              <strong>Privacy &amp; Data Notice</strong>
            </div>
            <p className="muted">{ws.consentNotice}</p>
          </div>

          <div className="stack-sm" role="group" aria-label="Start from a template">
            <strong>Start from a template (optional)</strong>
            <span className="subtle">
              It only fills in the choices below. Check and change them, then opt in; nothing is saved before that.
            </span>
            <div className="row">
              {ws.setupTemplates.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  className="btn btn-sm"
                  title={t.description}
                  onClick={() => {
                    const known = new Set(allTopics.map((x) => x.id));
                    setObTopics(t.topics.filter((x) => known.has(x)));
                    setObEvents(t.eventTypes);
                    setObMode(t.deliveryMode);
                    onNotify('info', `Filled in the ${t.name} template. Review the choices below, then opt in.`);
                  }}
                >
                  {t.name}
                  <span id={`tpl-${t.id}`} className="sr-only">: {t.description}</span>
                </button>
              ))}
            </div>
          </div>

          <div className="stack-sm">
            <strong>1. Pick at least one topic to watch</strong>
            <div className="chip-grid">
              {allTopics.map((t) => {
                const active = obTopics.includes(t.id);
                return (
                  <button
                    key={t.id}
                    type="button"
                    className={`chip ${active ? 'chip-watch' : ''}`}
                    aria-pressed={active}
                    onClick={() =>
                      setObTopics((prev) =>
                        prev.includes(t.id) ? prev.filter((x) => x !== t.id) : [...prev, t.id]
                      )
                    }
                  >
                    {active && <Check size={13} />}
                    <span>{t.id}</span>
                    {t.server && <span className="subtle">(server)</span>}
                  </button>
                );
              })}
            </div>
          </div>

          <div className="stack-sm">
            <strong>2. Kinds of messages you care about</strong>
            <div className="chip-grid">
              {ws.eventTypeOptions.map((opt) => {
                const active = obEvents.includes(opt.id);
                return (
                  <button
                    key={opt.id}
                    type="button"
                    className={`chip ${active ? 'chip-watch' : ''}`}
                    aria-pressed={active}
                    onClick={() =>
                      setObEvents((prev) =>
                        prev.includes(opt.id) ? prev.filter((x) => x !== opt.id) : [...prev, opt.id]
                      )
                    }
                  >
                    {active && <Check size={13} />}
                    <span>{opt.label}</span>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="stack-sm">
            <strong>3. Delivery preference</strong>
            <div className="grid-2">
              {ws.deliveryModeOptions.map((opt) => (
                <button
                  key={opt.id}
                  type="button"
                  className="card-subtle"
                  style={{
                    textAlign: 'left',
                    cursor: 'pointer',
                    borderColor: obMode === opt.id ? 'var(--accent)' : 'var(--border)',
                    background: obMode === opt.id ? 'var(--accent-soft)' : 'var(--bg-elevated)',
                  }}
                  onClick={() => setObMode(opt.id)}
                >
                  <div className="row-between">
                    <strong>{opt.label}</strong>
                    {obMode === opt.id && <CheckCircle2 size={16} color="#8ea1ff" />}
                  </div>
                  <p className="subtle" style={{ marginTop: 4 }}>
                    {opt.description}
                  </p>
                </button>
              ))}
            </div>
          </div>

          <div className="row" style={{ paddingTop: 6 }}>
            <button
              type="button"
              className="btn btn-primary"
              disabled={busy || !ws.intelligenceEnabled || obTopics.length === 0}
              onClick={() =>
                handleAction(async () => {
                  await api.optIn(guildId, obTopics, obEvents, obMode);
                  onNotify('success', 'You are opted in. Your personal alert workspace is ready.');
                  await loadWorkspace();
                  onServersChanged();
                })
              }
            >
              <CheckCircle2 size={16} />
              {busy ? 'Saving…' : 'Accept Notice & Opt In'}
            </button>
            {!ws.intelligenceEnabled && (
              <span className="subtle">Opt-in requires a server admin to enable Attention Intelligence first.</span>
            )}
          </div>
        </section>
      ) : (
        <>
          {/* Enrolled Tabs */}
          <div className="tabs" role="tablist">
            <TabBtn active={tab === 'overview'} onClick={() => setTab('overview')} icon={<Bell size={15} />}>
              Overview
            </TabBtn>
            <TabBtn active={tab === 'topics'} onClick={() => setTab('topics')} icon={<Tag size={15} />}>
              Topics &amp; Keywords
            </TabBtn>
            <TabBtn active={tab === 'channels'} onClick={() => setTab('channels')} icon={<Hash size={15} />}>
              Channels &amp; Kinds
            </TabBtn>
            <TabBtn active={tab === 'rules'} onClick={() => setTab('rules')} icon={<Wand2 size={15} />}>
              Custom Rules ({ws.profile.rules.length})
            </TabBtn>
            <TabBtn active={tab === 'delivery'} onClick={() => setTab('delivery')} icon={<Clock size={15} />}>
              Delivery &amp; Quiet Hours
            </TabBtn>
            <TabBtn active={tab === 'inbox'} onClick={() => setTab('inbox')} icon={<Inbox size={15} />}>
              Inbox
            </TabBtn>
          </div>

          {/* Tab 1: Overview */}
          {tab === 'overview' && (
            <div className="stack-lg">
              <div className="card stack-md">
                <div className="row-between">
                  <div className="stack-sm" style={{ gap: 4 }}>
                    <div className="row">
                      <h2>Enrollment Status</h2>
                      <span
                        className={`badge ${
                          ws.enrollment?.status === 'OPTED_IN' ? 'badge-success' : 'badge-warning'
                        }`}
                      >
                        {ws.enrollment?.status === 'OPTED_IN' ? 'Active (Opted In)' : 'Paused'}
                      </span>
                    </div>
                    <p className="subtle">
                      Delivery mode: <strong>{ws.enrollment?.deliveryMode}</strong> · Timezone:{' '}
                      <strong>{ws.enrollment?.timezone}</strong> · Hourly cap:{' '}
                      <strong>{ws.enrollment?.hourlyCap}</strong>
                    </p>
                  </div>

                  <div className="row">
                    {ws.enrollment?.status === 'OPTED_IN' ? (
                      <button
                        type="button"
                        className="btn"
                        disabled={busy}
                        onClick={() =>
                          handleAction(async () => {
                            await api.pause(guildId);
                            onNotify('info', 'Personal notifications paused.');
                            await loadWorkspace();
                            onServersChanged();
                          })
                        }
                      >
                        <PauseCircle size={15} /> Pause Alerts
                      </button>
                    ) : (
                      <button
                        type="button"
                        className="btn btn-primary"
                        disabled={busy}
                        onClick={() =>
                          handleAction(async () => {
                            await api.resume(guildId);
                            onNotify('success', 'Personal notifications resumed.');
                            await loadWorkspace();
                            onServersChanged();
                          })
                        }
                      >
                        <PlayCircle size={15} /> Resume Alerts
                      </button>
                    )}
                  </div>
                </div>

                <hr className="divider" />

                <div className="grid-4">
                  <StatBox label="Watched Topics" value={ws.profile.topics.length} sub={`${ws.profile.mutedTopics.length} muted`} />
                  <StatBox
                    label="Keywords"
                    value={ws.profile.keywords.length + ws.profile.alwaysKeywords.length}
                    sub={`${ws.profile.alwaysKeywords.length} always-notify`}
                  />
                  <StatBox
                    label="Channel Overrides"
                    value={ws.profile.highChannelIds.length + ws.profile.ignoredChannelIds.length}
                    sub={`${ws.profile.highChannelIds.length} important · ${ws.profile.ignoredChannelIds.length} ignored`}
                  />
                  <StatBox label="Custom Rules" value={ws.profile.rules.length} sub="Up to 20 allowed" />
                </div>
              </div>

              <div className="card stack-md" style={{ borderColor: 'rgba(239, 68, 68, 0.35)' }}>
                <div className="row-between">
                  <div className="stack-sm" style={{ gap: 4 }}>
                    <h3>Delete All Personal Data in {ws.guildName}</h3>
                    <p className="subtle">
                      Removes your enrollment, topics, keywords, channel settings, custom rules, notification
                      decisions, and feedback in this server. This cannot be undone.
                    </p>
                  </div>
                  <button
                    type="button"
                    className="btn btn-danger"
                    disabled={busy}
                    onClick={() => setForgetOpen(true)}
                  >
                    <Trash2 size={15} /> Forget My Data
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Tab 2: Topics & Keywords */}
          {tab === 'topics' && (
            <div className="stack-lg">
              <section className="card stack-md">
                <div className="row-between">
                  <div className="stack-sm" style={{ gap: 3 }}>
                    <h2>Topics</h2>
                    <p className="subtle">
                      Choose topics to watch or mute (max 25 each). If a topic is in both states, Mute wins.
                    </p>
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={busy}
                    onClick={() =>
                      handleAction(async () => {
                        const res = await api.saveTopics(guildId, watchTopics, muteTopics, seen.current.profile ?? undefined);
                        setWatchTopics(res.watchedTopics);
                        setMuteTopics(res.mutedTopics);
                        if (seen.current.profile) {
                          seen.current.profile = { ...seen.current.profile, topics: res.watchedTopics, mutedTopics: res.mutedTopics };
                        }
                        if (res.warning) {
                          onNotify('warning', res.warning);
                        } else {
                          onNotify('success', 'Topic preferences saved.');
                        }
                      })
                    }
                  >
                    Save Topics
                  </button>
                </div>

                <div className="card-subtle stack-sm" aria-label="Temporary interests">
                  <strong>Follow something for a few days</strong>
                  <span className="subtle">It stops by itself, e.g. a keyword during an incident week. Your saved topics and keywords don't change.</span>
                  <div className="row">
                    <select className="select" aria-label="Topic or keyword" value={tempType}
                      onChange={(e) => setTempType(e.target.value as 'TOPIC' | 'KEYWORD')}>
                      <option value="KEYWORD">Keyword</option>
                      <option value="TOPIC">Topic</option>
                    </select>
                    {tempType === 'TOPIC' ? (
                      <select className="select" aria-label="Topic" value={tempValue} onChange={(e) => setTempValue(e.target.value)}>
                        <option value="">Choose a topic…</option>
                        {allTopics.map((t) => (
                          <option key={t.id} value={t.id}>{t.id}</option>
                        ))}
                      </select>
                    ) : (
                      <input className="input" aria-label="Keyword" placeholder="e.g. kraken" value={tempValue}
                        onChange={(e) => setTempValue(e.target.value)} />
                    )}
                    <select className="select" aria-label="For how long" value={tempDays} onChange={(e) => setTempDays(Number(e.target.value))}>
                      <option value={1}>for 1 day</option>
                      <option value={3}>for 3 days</option>
                      <option value={7}>for 7 days</option>
                      <option value={14}>for 14 days</option>
                      <option value={30}>for 30 days</option>
                    </select>
                    <button type="button" className="btn btn-sm" disabled={busy || !tempValue.trim()}
                      onClick={() => handleAction(async () => {
                        await api.addTemporary(guildId, tempType, tempValue.trim(), tempDays);
                        setTempValue('');
                        onNotify('success', 'Following it for now.');
                        await loadWorkspace();
                      })}>
                      Follow
                    </button>
                  </div>
                  {ws.temporary.map((t) => (
                    <div key={t.id} className="row">
                      <span className="badge">{t.type === 'TOPIC' ? 'topic' : 'keyword'}</span>
                      <strong>{t.value}</strong>
                      <span className="subtle">until {new Date(t.until).toLocaleString()}</span>
                      <button type="button" className="btn btn-sm" disabled={busy} aria-label={`Stop following ${t.value}`}
                        onClick={() => handleAction(async () => {
                          await api.removeTemporary(guildId, t.id);
                          await loadWorkspace();
                        })}>
                        Stop
                      </button>
                    </div>
                  ))}
                </div>

                <div className="stack-sm">
                  {allTopics.map((t) => {
                    const isWatch = watchTopics.includes(t.id);
                    const isMute = muteTopics.includes(t.id);
                    return (
                      <div key={t.id} className="card-subtle row-between">
                        <div className="stack-sm" style={{ gap: 2 }}>
                          <div className="row">
                            <strong>{t.id}</strong>
                            {t.server && <span className="badge badge-accent">Server Topic</span>}
                          </div>
                          {t.terms.length > 0 && (
                            <span className="subtle">Terms: {t.terms.join(', ')}</span>
                          )}
                        </div>
                        <div className="segmented" role="group" aria-label={`Topic ${t.id}`}>
                          <button
                            type="button"
                            aria-pressed={!isWatch && !isMute}
                            className={!isWatch && !isMute ? 'active' : ''}
                            onClick={() => {
                              setWatchTopics((p) => p.filter((x) => x !== t.id));
                              setMuteTopics((p) => p.filter((x) => x !== t.id));
                            }}
                          >
                            Neutral
                          </button>
                          <button
                            type="button"
                            aria-pressed={isWatch}
                            className={isWatch ? 'active-good' : ''}
                            onClick={() => {
                              setMuteTopics((p) => p.filter((x) => x !== t.id));
                              setWatchTopics((p) => (p.includes(t.id) ? p : [...p, t.id]));
                            }}
                          >
                            Watch
                          </button>
                          <button
                            type="button"
                            aria-pressed={isMute}
                            className={isMute ? 'active-warn' : ''}
                            onClick={() => {
                              setWatchTopics((p) => p.filter((x) => x !== t.id));
                              setMuteTopics((p) => (p.includes(t.id) ? p : [...p, t.id]));
                            }}
                          >
                            Mute
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </section>

              <section className="card stack-md">
                <div className="row-between">
                  <div className="stack-sm" style={{ gap: 3 }}>
                    <h2>Keywords</h2>
                    <p className="subtle">
                      Comma or newline separated phrases (2–64 characters each, max 100 per list).
                    </p>
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={busy}
                    onClick={() =>
                      handleAction(async () => {
                        const updated = await api.saveKeywords(guildId, watchKeywordsText, alwaysKeywordsText, seen.current.profile ?? undefined);
                        seen.current.profile = updated;
                        setWatchKeywordsText(updated.keywords.join(', '));
                        setAlwaysKeywordsText(updated.alwaysKeywords.join(', '));
                        onNotify('success', 'Keywords saved.');
                      })
                    }
                  >
                    Save Keywords
                  </button>
                </div>

                <div className="grid-2">
                  <div className="field">
                    <label htmlFor="kw-watch">Watch Keywords (boost relevance)</label>
                    <textarea
                      id="kw-watch"
                      className="textarea"
                      placeholder="e.g. redis, migration, checkout api"
                      value={watchKeywordsText}
                      onChange={(e) => setWatchKeywordsText(e.target.value)}
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="kw-always">Always-Notify Keywords (send immediately)</label>
                    <textarea
                      id="kw-always"
                      className="textarea"
                      placeholder="e.g. sev1, prod down, rollback"
                      value={alwaysKeywordsText}
                      onChange={(e) => setAlwaysKeywordsText(e.target.value)}
                    />
                  </div>
                </div>
              </section>
            </div>
          )}

          {/* Tab 3: Channels & Message Kinds */}
          {tab === 'channels' && (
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
                          <div className="row">
                            <Hash size={15} color="var(--text-subtle)" />
                            <strong>{ch.name}</strong>
                            <span className="badge">{ch.type}</span>
                            {ch.isPrivate && <span className="badge">Private</span>}
                            {!ch.botHasAccess && (
                              <span className="badge badge-warning">Bot lacks View Channel</span>
                            )}
                          </div>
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
                          setEventTypes((prev) =>
                            prev.includes(opt.id) ? prev.filter((x) => x !== opt.id) : [...prev, opt.id]
                          )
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
                            setFollowedKinds((prev) =>
                              prev.includes(kind.id) ? prev.filter((x) => x !== kind.id) : [...prev, kind.id]
                            )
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
          )}

          {/* Tab 4: Custom Rules */}
          {tab === 'rules' && (
            <div className="stack-lg">
              <section className="card stack-md">
                <div className="row">
                  <Sparkles size={18} color="#8ea1ff" />
                  <h2>Describe a Rule in Plain Words</h2>
                </div>
                <p className="subtle">
                  Enter what you want to be alerted about (for example:{' '}
                  <code>alert me when someone says "deploy failed" in #qa</code>) to pre-fill the rule builder
                  below for review.
                </p>
                <div className="row">
                  <input
                    type="text"
                    aria-label="Plain-language rule description"
                    className="input"
                    style={{ flex: 1, minWidth: 240 }}
                    placeholder='e.g. alert me when someone mentions "billing outage" or "payment error"'
                    value={proposalText}
                    onChange={(e) => setProposalText(e.target.value)}
                  />
                  <button
                    type="button"
                    className="btn"
                    disabled={busy || proposalText.trim().length < 5}
                    onClick={() =>
                      handleAction(async () => {
                        const draft = await api.proposeRule(guildId, proposalText);
                        setRuleName(draft.name);
                        setRulePhrases(draft.phrases.join(', '));
                        setRuleAllPhrases(draft.allPhrases);
                        setRuleTopics(draft.topics);
                        setRuleEvents(draft.eventTypes);
                        setRuleChannels(draft.channelIds);
                        setRuleAction(draft.action);
                        onNotify(
                          draft.warnings?.length ? 'warning' : 'info',
                          (draft.aiDrafted
                            ? 'Drafted with AI help and filled in below. Check it, then click Save Rule.'
                            : 'Draft rule populated below. Review and click Save Rule.') +
                            (draft.warnings?.length ? ' ' + draft.warnings.join(' ') : ''),
                        );
                      })
                    }
                  >
                    <Sparkles size={15} /> Draft Rule
                  </button>
                </div>
              </section>

              <section className="card stack-md">
                <h2>Create Custom Rule</h2>
                <div className="grid-2">
                  <div className="field">
                    <label htmlFor="rule-name">Rule Name (1–60 characters)</label>
                    <input
                      id="rule-name"
                      className="input"
                      maxLength={60}
                      placeholder="e.g. QA deploy failures"
                      value={ruleName}
                      onChange={(e) => setRuleName(e.target.value)}
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="rule-action">Action when matched</label>
                    <select
                      id="rule-action"
                      className="select"
                      value={ruleAction}
                      onChange={(e) => setRuleAction(e.target.value as 'NOTIFY' | 'IMPORTANT' | 'DIGEST' | 'NEVER')}
                    >
                      <option value="NOTIFY">Notify me right away</option>
                      <option value="IMPORTANT">Treat as important (score normally)</option>
                      <option value="DIGEST">Only in my digest (never a DM by itself; critical alerts still interrupt)</option>
                      <option value="NEVER">Never notify me</option>
                    </select>
                  </div>
                </div>

                <div className="grid-2">
                  <div className="field">
                    <label htmlFor="rule-phrases">Phrases (comma-separated, max 10)</label>
                    <input
                      id="rule-phrases"
                      className="input"
                      placeholder="e.g. deploy failed, build failed"
                      value={rulePhrases}
                      onChange={(e) => setRulePhrases(e.target.value)}
                    />
                  </div>
                  <div className="field">
                    <label>Phrase Match Mode</label>
                    <div className="segmented" style={{ alignSelf: 'flex-start' }}>
                      <button
                        type="button"
                        className={!ruleAllPhrases ? 'active' : ''}
                        onClick={() => setRuleAllPhrases(false)}
                      >
                        Match ANY phrase
                      </button>
                      <button
                        type="button"
                        className={ruleAllPhrases ? 'active' : ''}
                        onClick={() => setRuleAllPhrases(true)}
                      >
                        Match ALL phrases
                      </button>
                    </div>
                  </div>
                </div>

                <div className="stack-sm">
                  <span className="subtle">Optional Topic filter (leave empty for any)</span>
                  <div className="chip-grid">
                    {allTopics.map((t) => {
                      const active = ruleTopics.includes(t.id);
                      return (
                        <button
                          key={t.id}
                          type="button"
                          className={`chip ${active ? 'chip-watch' : ''}`}
                          aria-pressed={active}
                          onClick={() =>
                            setRuleTopics((p) => (p.includes(t.id) ? p.filter((x) => x !== t.id) : [...p, t.id]))
                          }
                        >
                          {t.id}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="stack-sm">
                  <span className="subtle">Optional Message Kind filter (leave empty for any)</span>
                  <div className="chip-grid">
                    {ws.eventTypeOptions.map((ev) => {
                      const active = ruleEvents.includes(ev.id);
                      return (
                        <button
                          key={ev.id}
                          type="button"
                          className={`chip ${active ? 'chip-watch' : ''}`}
                          aria-pressed={active}
                          onClick={() =>
                            setRuleEvents((p) => (p.includes(ev.id) ? p.filter((x) => x !== ev.id) : [...p, ev.id]))
                          }
                        >
                          {ev.label}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="stack-sm">
                  <span className="subtle">Optional Visible Channel filter (leave empty for anywhere)</span>
                  <div className="chip-grid">
                    {ws.visibleChannels.map((ch) => {
                      const active = ruleChannels.includes(ch.id);
                      return (
                        <button
                          key={ch.id}
                          type="button"
                          className={`chip ${active ? 'chip-high' : ''}`}
                          aria-pressed={active}
                          onClick={() =>
                            setRuleChannels((p) =>
                              p.includes(ch.id) ? p.filter((x) => x !== ch.id) : [...p, ch.id]
                            )
                          }
                        >
                          #{ch.name}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="row">
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={busy || ws.profile.rules.length >= 20}
                    onClick={() =>
                      handleAction(async () => {
                        const phrases = rulePhrases
                          .split(',')
                          .map((s) => s.trim())
                          .filter(Boolean);
                        const saved = await api.addRule(guildId, {
                          name: ruleName,
                          phrases,
                          allPhrases: ruleAllPhrases,
                          topics: ruleTopics,
                          eventTypes: ruleEvents,
                          channelIds: ruleChannels,
                          action: ruleAction,
                        });
                        setRuleName('');
                        setRulePhrases('');
                        setRuleAllPhrases(false);
                        setRuleTopics([]);
                        setRuleEvents([]);
                        setRuleChannels([]);
                        onNotify(
                          saved.warnings?.length ? 'warning' : 'success',
                          'Custom rule saved.' + (saved.warnings?.length ? ' ' + saved.warnings.join(' ') : ''),
                        );
                        await loadWorkspace();
                      })
                    }
                  >
                    <Plus size={15} /> Save Rule
                  </button>
                </div>
              </section>

              <section className="card stack-md">
                <h2>Your Custom Rules ({ws.profile.rules.length} / 20)</h2>
                {ws.profile.rules.length === 0 ? (
                  <p className="subtle">No custom rules yet. Create one above to combine words, topics, kinds, or channels.</p>
                ) : (
                  <div className="stack-sm">
                    {ws.profile.rules.map((rule) => (
                      <div key={rule.id ?? rule.name} className="card-subtle row-between">
                        <div className="stack-sm" style={{ gap: 3 }}>
                          <div className="row">
                            <strong>{rule.name}</strong>
                            <span
                              className={`badge ${
                                rule.action === 'NOTIFY'
                                  ? 'badge-success'
                                  : rule.action === 'NEVER'
                                  ? 'badge-danger'
                                  : 'badge-accent'
                              }`}
                            >
                              {rule.action === 'DIGEST' ? 'DIGEST ONLY' : rule.action}
                            </span>
                            {rule.id && ws.snoozedUntil[rule.id] && (
                              <span className="badge">
                                Snoozed {ws.snoozedUntil[rule.id].startsWith('9999') ? 'until you resume it'
                                  : `until ${new Date(ws.snoozedUntil[rule.id]).toLocaleString()}`}
                              </span>
                            )}
                          </div>
                          <span className="muted" style={{ fontSize: 13.5 }}>
                            {formatRuleDescription(rule)}
                          </span>
                        </div>
                        {rule.id && (
                          <div className="row">
                          {ws.snoozedUntil[rule.id] ? (
                            <button type="button" className="btn btn-sm" disabled={busy}
                              onClick={() => handleAction(async () => {
                                await api.snoozeRule(guildId, rule.id!, 'resume');
                                onNotify('success', `“${rule.name}” matches again.`);
                                await loadWorkspace();
                              })}>
                              Resume
                            </button>
                          ) : (
                            <select className="select" aria-label={`Snooze ${rule.name}`} disabled={busy} value=""
                              onChange={(e) => {
                                const d = e.target.value as '1h' | '1d' | '1w' | 'forever';
                                if (!d) return;
                                void handleAction(async () => {
                                  await api.snoozeRule(guildId, rule.id!, d);
                                  onNotify('success', `“${rule.name}” is snoozed.`);
                                  await loadWorkspace();
                                });
                              }}>
                              <option value="">Snooze…</option>
                              <option value="1h">for 1 hour</option>
                              <option value="1d">for 1 day</option>
                              <option value="1w">for 1 week</option>
                              <option value="forever">until I resume it</option>
                            </select>
                          )}
                          <button
                            type="button"
                            className="btn btn-danger btn-sm"
                            disabled={busy}
                            onClick={() =>
                              handleAction(async () => {
                                await api.removeRule(guildId, rule.id!);
                                onNotify('info', `Removed rule “${rule.name}”.`);
                                await loadWorkspace();
                              })
                            }
                          >
                            <Trash2 size={14} /> Delete
                          </button>
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </section>
            </div>
          )}

          {/* Tab 5: Delivery & Quiet Hours */}
          {tab === 'delivery' && (
            <section className="card stack-md">
              <div className="row-between">
                <div>
                  <h2>Delivery &amp; Schedule</h2>
                  <p className="subtle">Control how and when Attention Bot sends notifications to you.</p>
                </div>
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={busy}
                  onClick={() =>
                    handleAction(async () => {
                      const quietHours = quietEnabled ? `${quietStart}-${quietEnd}` : '';
                      await api.saveNotifications(guildId, {
                        deliveryMode,
                        digestTime,
                        quietHours,
                        timezone,
                        hourlyCap,
                        skipNativePings: !alsoDmOnMention,
                        ageRestrictedOptIn,
                      }, seen.current.enrollment);
                      onNotify('success', 'Notification schedule saved.');
                      await loadWorkspace();
                    })
                  }
                >
                  Save Schedule
                </button>
              </div>

              <SwitchRow
                label="Also DM me when I'm @mentioned"
                description="Off (default): Discord's own mention ping is enough, so the bot doesn't DM you again. On: the bot DMs you too, under your usual settings. Saved with Save Schedule."
                checked={alsoDmOnMention}
                onChange={setAlsoDmOnMention}
              />
              <SwitchRow
                label="Include age-restricted (NSFW) channels"
                description="Off (default): you're never alerted about age-restricted channels, even ones you can open. On: you are, if this server's admins allow them. Saved with Save Schedule."
                checked={ageRestrictedOptIn}
                onChange={setAgeRestrictedOptIn}
              />

              <div className="grid-2">
                {ws.deliveryModeOptions.map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    className="card-subtle"
                    style={{
                      textAlign: 'left',
                      cursor: 'pointer',
                      borderColor: deliveryMode === opt.id ? 'var(--accent)' : 'var(--border)',
                      background: deliveryMode === opt.id ? 'var(--accent-soft)' : 'var(--bg-elevated)',
                    }}
                    onClick={() => setDeliveryMode(opt.id)}
                  >
                    <div className="row-between">
                      <strong>{opt.label}</strong>
                      {deliveryMode === opt.id && <CheckCircle2 size={16} color="#8ea1ff" />}
                    </div>
                    <p className="subtle" style={{ marginTop: 4 }}>
                      {opt.description}
                    </p>
                  </button>
                ))}
              </div>

              <div className="grid-3">
                <div className="field">
                  <label htmlFor="digest-time">Daily Digest Time (24h)</label>
                  <input
                    id="digest-time"
                    type="time"
                    className="input"
                    value={digestTime}
                    onChange={(e) => setDigestTime(e.target.value)}
                  />
                </div>

                <div className="field">
                  <label htmlFor="tz-input">
                    Time Zone{' '}
                    <button
                      type="button"
                      className="btn-ghost btn-sm"
                      style={{ padding: '0 6px', fontSize: 12 }}
                      onClick={() => {
                        const localTz = Intl.DateTimeFormat().resolvedOptions().timeZone;
                        if (localTz) setTimezone(localTz);
                      }}
                    >
                      Use browser ({Intl.DateTimeFormat().resolvedOptions().timeZone})
                    </button>
                  </label>
                  <input
                    id="tz-input"
                    list="tz-suggestions"
                    className="input"
                    value={timezone}
                    onChange={(e) => setTimezone(e.target.value)}
                  />
                  <datalist id="tz-suggestions">
                    {COMMON_TIMEZONES.map((z) => (
                      <option key={z} value={z} />
                    ))}
                  </datalist>
                </div>

                <div className="field">
                  <label htmlFor="hourly-cap">Max Immediate Alerts / Hour (1–30)</label>
                  <input
                    id="hourly-cap"
                    type="number"
                    min={1}
                    max={30}
                    className="input"
                    value={hourlyCap}
                    onChange={(e) => setHourlyCap(e.target.value)}
                  />
                </div>
              </div>

              <div className="card-subtle stack-md">
                <div className="row-between">
                  <div>
                    <strong>Quiet Hours</strong>
                    <p className="subtle">Suppress immediate DMs during these local hours (digests still arrive).</p>
                  </div>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={quietEnabled}
                    aria-label="Enable quiet hours"
                    className="switch"
                    onClick={() => setQuietEnabled((v) => !v)}
                  >
                    <span className="switch-knob" />
                  </button>
                </div>

                {quietEnabled && (
                  <div className="grid-2" style={{ maxWidth: 420 }}>
                    <div className="field">
                      <label htmlFor="quiet-start">Quiet Start</label>
                      <input
                        id="quiet-start"
                        type="time"
                        className="input"
                        value={quietStart}
                        onChange={(e) => setQuietStart(e.target.value)}
                      />
                    </div>
                    <div className="field">
                      <label htmlFor="quiet-end">Quiet End</label>
                      <input
                        id="quiet-end"
                        type="time"
                        className="input"
                        value={quietEnd}
                        onChange={(e) => setQuietEnd(e.target.value)}
                      />
                    </div>
                  </div>
                )}
              </div>
            </section>
          )}

          {/* Tab 6: Notification Inbox */}
          {tab === 'inbox' && (
            <section className="card stack-md">
              <div className="row-between">
                <div>
                  <h2>Notification Inbox (Last 7 Days)</h2>
                  <p className="subtle">
                    Deleted messages and channels you can no longer view are filtered out automatically.
                  </p>
                </div>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={inboxLoading}
                  onClick={() => void loadInbox(inboxPage)}
                >
                  <RefreshCw size={14} /> Refresh
                </button>
              </div>

              {inboxLoading ? (
                <p className="muted">Loading inbox…</p>
              ) : !inboxData || inboxData.items.length === 0 ? (
                <div className="card-subtle">
                  <p className="muted">No notifications found in the last 7 days for your visible channels.</p>
                </div>
              ) : (
                <div className="stack-md">
                  {inboxData.items.map((item) => {
                    const fb = feedbackResults[item.decisionId];
                    const applied = appliedFeedback[item.decisionId];
                    const isWhyOpen = Boolean(expandedWhy[item.decisionId]);
                    const isFeedbackOpen = openFeedbackId === item.decisionId;

                    return (
                      <div key={item.decisionId} className="card-subtle stack-sm">
                        <div className="row-between">
                          <div className="row">
                            <span className="badge badge-accent">{item.eventType}</span>
                            <span className="badge">{item.outcome}</span>
                            <span className="subtle">#{item.channelName}</span>
                            <span className="subtle">Score {item.score}</span>
                          </div>
                          <span className="subtle">{formatRelativeTime(item.createdAt)}</span>
                        </div>

                        <p style={{ fontSize: 14.5 }}>
                          {item.text ?? (
                            <span className="subtle">
                              (Message preview expired per server retention policy.)
                            </span>
                          )}
                        </p>

                        <div className="row-between" style={{ paddingTop: 4 }}>
                          <div className="row">
                            <a
                              href={item.jumpUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="btn btn-sm"
                            >
                              Open in Discord <ExternalLink size={13} />
                            </a>
                            <button
                              type="button"
                              className="btn btn-sm"
                              onClick={() =>
                                setExpandedWhy((p) => ({ ...p, [item.decisionId]: !isWhyOpen }))
                              }
                            >
                              {isWhyOpen ? 'Hide Why' : 'Why am I seeing this?'}
                            </button>
                          </div>

                          <div className="row">
                            <button
                              type="button"
                              className="btn btn-sm"
                              disabled={busy}
                              onClick={() =>
                                handleAction(async () => {
                                  await api.submitFeedback(guildId, item.decisionId, true, null);
                                  setOpenFeedbackId(null);
                                  onNotify('success', 'Marked as useful.');
                                })
                              }
                            >
                              <ThumbsUp size={13} /> Useful
                            </button>
                            <button
                              type="button"
                              className="btn btn-sm"
                              disabled={busy}
                              onClick={() =>
                                setOpenFeedbackId(isFeedbackOpen ? null : item.decisionId)
                              }
                            >
                              <ThumbsDown size={13} /> Not useful
                            </button>
                          </div>
                        </div>

                        {isWhyOpen && (
                          <div className="banner banner-info" style={{ flexDirection: 'column', gap: 6 }}>
                            <strong>Explanation</strong>
                            <span>{item.explanation}</span>
                          </div>
                        )}

                        {isFeedbackOpen && (
                          <div className="card stack-sm" style={{ padding: 14 }}>
                            <strong style={{ fontSize: 13.5 }}>What was off about this alert?</strong>
                            <div className="row">
                              <select
                                aria-label="Feedback reason"
                                className="select"
                                style={{ maxWidth: 280 }}
                                value={selectedReason}
                                onChange={(e) => setSelectedReason(e.target.value)}
                              >
                                {ws.feedbackReasonOptions.map((r) => (
                                  <option key={r.id} value={r.id}>
                                    {r.label}
                                  </option>
                                ))}
                              </select>
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                disabled={busy}
                                onClick={() =>
                                  handleAction(async () => {
                                    const res = await api.submitFeedback(
                                      guildId,
                                      item.decisionId,
                                      false,
                                      selectedReason
                                    );
                                    setFeedbackResults((p) => ({ ...p, [item.decisionId]: res }));
                                    setOpenFeedbackId(null);
                                    onNotify('info', 'Feedback recorded.');
                                  })
                                }
                              >
                                Submit Feedback
                              </button>
                            </div>
                          </div>
                        )}

                        {fb?.suggestionDescription && fb.reason && !applied && (
                          <div className="banner banner-warning row-between">
                            <div>
                              <strong>Suggested adjustment:</strong> {fb.suggestionDescription}
                            </div>
                            <button
                              type="button"
                              className="btn btn-primary btn-sm"
                              disabled={busy}
                              onClick={() =>
                                handleAction(async () => {
                                  const res = await api.applyFeedback(guildId, item.decisionId, fb.reason!);
                                  setAppliedFeedback((p) => ({ ...p, [item.decisionId]: res.message }));
                                  onNotify('success', `Applied: ${res.message}`);
                                  await loadWorkspace();
                                })
                              }
                            >
                              Apply Change
                            </button>
                          </div>
                        )}

                        {applied && (
                          <div className="banner banner-success row-between">
                            <div>
                              <CheckCircle2 size={16} /> Applied setting change: {applied}
                            </div>
                            <button
                              type="button"
                              className="btn btn-sm"
                              disabled={busy}
                              onClick={() =>
                                handleAction(async () => {
                                  const res = await api.undoFeedback(guildId, item.decisionId);
                                  setAppliedFeedback((p) => {
                                    const next = { ...p };
                                    delete next[item.decisionId];
                                    return next;
                                  });
                                  onNotify('info', res.message);
                                  await loadWorkspace();
                                })
                              }
                            >
                              Undo
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}

                  <div className="row-between">
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={inboxPage === 0 || inboxLoading}
                      onClick={() => void loadInbox(Math.max(0, inboxPage - 1))}
                    >
                      Previous
                    </button>
                    <span className="subtle">Page {inboxPage + 1}</span>
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={!inboxData.hasMore || inboxLoading}
                      onClick={() => void loadInbox(inboxPage + 1)}
                    >
                      Next
                    </button>
                  </div>
                </div>
              )}
            </section>
          )}
        </>
      )}

      <ConfirmModal
        open={forgetOpen}
        title={`Delete all personal data in ${ws.guildName}?`}
        body="This permanently removes your opt-in enrollment, watched/muted topics, keywords, channel overrides, custom rules, notification decisions, and feedback for this server."
        confirmLabel="Yes, Delete My Data"
        danger
        busy={busy}
        onCancel={() => setForgetOpen(false)}
        onConfirm={() =>
          handleAction(async () => {
            await api.forgetMember(guildId);
            setForgetOpen(false);
            onNotify('info', 'All your personal data in this server has been deleted.');
            await loadWorkspace();
            onServersChanged();
          })
        }
      />
    </div>
  );
}

function TabBtn({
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

function StatBox({ label, value, sub }: { label: string; value: number; sub: string }) {
  return (
    <div className="card-subtle stack-sm" style={{ gap: 2 }}>
      <span className="subtle">{label}</span>
      <strong style={{ fontSize: 22 }}>{value}</strong>
      <span className="subtle">{sub}</span>
    </div>
  );
}
