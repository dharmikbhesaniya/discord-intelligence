import { useEffect, useMemo, useRef, useState } from 'react';
import { api, ApiError } from '../../api';
import type { CustomKind, CustomRule, FeedbackResult, InboxPageResponse, MemberProfile, MemberWorkspace as MemberWs } from '../../types';

export type MemberTab = 'overview' | 'topics' | 'channels' | 'rules' | 'delivery' | 'inbox';

/**
 * A member's settings page for one server: its data and every form's state. All of it lives here, above the tabs, so
 * switching tabs keeps unsaved edits.
 */
export function useMemberWorkspace(
  guildId: string,
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void,
) {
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

  return {
    ws, loading, loadError, tab, setTab, forgetOpen, setForgetOpen, busy, seen,
    obTopics, setObTopics, obEvents, setObEvents, obMode, setObMode,
    watchTopics, setWatchTopics, muteTopics, setMuteTopics,
    watchKeywordsText, setWatchKeywordsText, alwaysKeywordsText, setAlwaysKeywordsText,
    highChannels, setHighChannels, ignoredChannels, setIgnoredChannels, channelFilter, setChannelFilter,
    eventTypes, setEventTypes, customKinds, followedKinds, setFollowedKinds,
    kindName, setKindName, kindWords, setKindWords,
    proposalText, setProposalText, ruleName, setRuleName, rulePhrases, setRulePhrases,
    ruleAllPhrases, setRuleAllPhrases, ruleTopics, setRuleTopics, ruleEvents, setRuleEvents,
    ruleChannels, setRuleChannels, ruleAction, setRuleAction,
    tempType, setTempType, tempValue, setTempValue, tempDays, setTempDays,
    deliveryMode, setDeliveryMode, digestTime, setDigestTime, quietEnabled, setQuietEnabled,
    quietStart, setQuietStart, quietEnd, setQuietEnd, timezone, setTimezone, hourlyCap, setHourlyCap,
    alsoDmOnMention, setAlsoDmOnMention, ageRestrictedOptIn, setAgeRestrictedOptIn,
    inboxPage, inboxData, inboxLoading, expandedWhy, setExpandedWhy, openFeedbackId, setOpenFeedbackId,
    selectedReason, setSelectedReason, feedbackResults, setFeedbackResults, appliedFeedback, setAppliedFeedback,
    loadWorkspace, loadInbox, allTopics, filteredChannels, formatRuleDescription, applyKinds, handleAction,
  };
}

export type MemberState = ReturnType<typeof useMemberWorkspace>;

export interface MemberTabProps {
  m: MemberState;
  ws: MemberWs;
  guildId: string;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
  onServersChanged: () => void;
}
