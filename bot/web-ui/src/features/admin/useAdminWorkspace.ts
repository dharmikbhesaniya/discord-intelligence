import { useEffect, useMemo, useState } from 'react';
import { api, ApiError } from '../../api';
import type { AdminWorkspace as AdminWs, MessageSources } from '../../types';

export type AdminTab = 'policy' | 'topics' | 'sharing' | 'audit';

/** The server owner page's data and form state, kept here so switching tabs doesn't lose unsaved edits. */
export function useAdminWorkspace(
  guildId: string,
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void,
) {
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

  return {
    ws, setWs, loading, loadError, tab, setTab, busy,
    intelligenceEnabled, setIntelligenceEnabled, allowDm, setAllowDm, allowModel, setAllowModel,
    confirmModelNotice, setConfirmModelNotice, allChannels, setAllChannels, excludePrivate, setExcludePrivate,
    retentionDays, setRetentionDays, contentTtlHours, setContentTtlHours,
    includedChannelIds, setIncludedChannelIds, excludedChannelIds, setExcludedChannelIds,
    sources, setSources, channelFilter, setChannelFilter,
    topicName, setTopicName, topicWords, setTopicWords,
    shareChannelId, setShareChannelId, shareRoleId, setShareRoleId,
    loadWorkspace, syncPolicy, filteredChannels, slugPreview, runAction,
  };
}

export type AdminState = ReturnType<typeof useAdminWorkspace>;

export interface AdminTabProps {
  a: AdminState;
  ws: AdminWs;
  guildId: string;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
  onServersChanged: () => void;
}
