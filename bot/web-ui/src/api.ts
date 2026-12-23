import type {
  AdminWorkspace,
  AuthState,
  CustomRule,
  Enrollment,
  EverywhereFilter,
  EverywhereResponse,
  FollowUpsResponse,
  FeedbackResult,
  InboxPageResponse,
  MessageSources,
  MemberProfile,
  MemberWorkspace,
  ServerListResponse,
  ServerTopic,
  ShareRule,
  TemporaryInterest,
  TopicSaveResponse,
} from './types';

export class ApiError extends Error {
  status: number;
  code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method ?? 'GET').toUpperCase();
  const headers = new Headers(init.headers);
  if (method !== 'GET' && method !== 'HEAD') {
    headers.set('X-Requested-With', 'AttentionWeb');
  }
  if (init.body !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  const res = await fetch(path, {
    ...init,
    method,
    headers,
    credentials: 'same-origin',
  });

  if (res.status === 204) {
    return undefined as T;
  }

  const text = await res.text();
  const data = text ? safeJson(text) : null;

  if (!res.ok) {
    const msg =
      data && typeof data === 'object' && 'error' in data && typeof data.error === 'string'
        ? data.error
        : `Request failed with status ${res.status}`;
    const code =
      data && typeof data === 'object' && 'code' in data && typeof data.code === 'string'
        ? data.code
        : 'ERROR';
    throw new ApiError(res.status, code, msg);
  }

  return data as T;
}

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

export const api = {
  authMe: () => request<AuthState>('/api/auth/me'),

  devLogin: (userId: string, username: string) =>
    request<AuthState>('/api/auth/dev-login', {
      method: 'POST',
      body: JSON.stringify({ userId, username }),
    }),

  logout: () => request<void>('/api/auth/logout', { method: 'POST' }),

  listServers: () => request<ServerListResponse>('/api/servers'),

  // DEV-25: across all of the member's servers
  everywhere: (f: EverywhereFilter, page: number) => {
    const q = new URLSearchParams({ days: String(f.days), page: String(page) });
    if (f.server) q.set('server', f.server);
    if (f.kind) q.set('kind', f.kind);
    if (f.outcome) q.set('outcome', f.outcome);
    if (f.q.trim()) q.set('q', f.q.trim());
    if (f.topic.trim()) q.set('topic', f.topic.trim());
    if (f.saved) q.set('saved', 'true');
    return request<EverywhereResponse>(`/api/me/inbox?${q.toString()}`);
  },

  setSaved: (guildId: string, messageId: string, saved: boolean) =>
    request<void>(`/api/me/saved/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, {
      method: saved ? 'PUT' : 'DELETE',
    }),

  savePreferences: (combineDigests: boolean) =>
    request<{ combineDigests: boolean }>('/api/me/preferences', {
      method: 'PUT',
      body: JSON.stringify({ combineDigests }),
    }),

  // DEV-26
  followUps: (all: boolean) => request<FollowUpsResponse>(`/api/me/follow-ups?all=${all}`),

  setFollowUpState: (guildId: string, messageId: string, state: 'OPEN' | 'DONE' | 'DISMISSED') =>
    request<void>(`/api/me/follow-ups/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, {
      method: 'PUT',
      body: JSON.stringify({ state }),
    }),

  // DEV-28
  snoozeRule: (guildId: string, ruleId: string, duration: '1h' | '1d' | '1w' | 'forever' | 'resume') =>
    request<Record<string, string>>(
      `/api/servers/${encodeURIComponent(guildId)}/member/rules/${encodeURIComponent(ruleId)}/snooze`,
      { method: 'PUT', body: JSON.stringify({ duration }) }
    ),

  addTemporary: (guildId: string, type: 'TOPIC' | 'KEYWORD', value: string, days: number) =>
    request<TemporaryInterest[]>(`/api/servers/${encodeURIComponent(guildId)}/member/temporary`, {
      method: 'POST',
      body: JSON.stringify({ type, value, days }),
    }),

  removeTemporary: (guildId: string, id: string) =>
    request<TemporaryInterest[]>(
      `/api/servers/${encodeURIComponent(guildId)}/member/temporary/${encodeURIComponent(id)}`,
      { method: 'DELETE' }
    ),

  setReminder: (guildId: string, messageId: string, at: string) =>
    request<{ at: string }>(`/api/me/reminders/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, {
      method: 'PUT',
      body: JSON.stringify({ at }),
    }),

  cancelReminder: (guildId: string, messageId: string) =>
    request<void>(`/api/me/reminders/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, { method: 'DELETE' }),

  // Member endpoints
  memberWorkspace: (guildId: string) =>
    request<MemberWorkspace>(`/api/servers/${encodeURIComponent(guildId)}/member`),

  optIn: (guildId: string, topics: string[], eventTypes: string[], deliveryMode: string) =>
    request<Enrollment>(`/api/servers/${encodeURIComponent(guildId)}/member/opt-in`, {
      method: 'POST',
      body: JSON.stringify({ topics, eventTypes, deliveryMode }),
    }),

  pause: (guildId: string) =>
    request<Enrollment>(`/api/servers/${encodeURIComponent(guildId)}/member/pause`, { method: 'POST' }),

  resume: (guildId: string) =>
    request<Enrollment>(`/api/servers/${encodeURIComponent(guildId)}/member/resume`, { method: 'POST' }),

  forgetMember: (guildId: string) =>
    request<{ deleted: number }>(`/api/servers/${encodeURIComponent(guildId)}/member/data`, {
      method: 'DELETE',
    }),

  // DEV-24: `previous` is what the page loaded; the server refuses (409) a section changed since, instead of overwriting it.
  saveTopics: (guildId: string, watch: string[], mute: string[], previous?: MemberProfile) =>
    request<TopicSaveResponse>(`/api/servers/${encodeURIComponent(guildId)}/member/topics`, {
      method: 'PUT',
      body: JSON.stringify({ watch, mute, previous }),
    }),

  saveKeywords: (guildId: string, watch: string, always: string, previous?: MemberProfile) =>
    request<MemberProfile>(`/api/servers/${encodeURIComponent(guildId)}/member/keywords`, {
      method: 'PUT',
      body: JSON.stringify({ watch, always, previous }),
    }),

  saveChannels: (guildId: string, highChannelIds: string[], ignoredChannelIds: string[], previous?: MemberProfile) =>
    request<MemberProfile>(`/api/servers/${encodeURIComponent(guildId)}/member/channels`, {
      method: 'PUT',
      body: JSON.stringify({ highChannelIds, ignoredChannelIds, previous }),
    }),

  saveEvents: (guildId: string, eventTypes: string[], customKindIds: string[], previous?: MemberProfile) =>
    request<MemberProfile>(`/api/servers/${encodeURIComponent(guildId)}/member/events`, {
      method: 'PUT',
      body: JSON.stringify({ eventTypes, customKindIds, previous }),
    }),

  addCustomKind: (guildId: string, name: string, words: string) =>
    request<MemberProfile>(`/api/servers/${encodeURIComponent(guildId)}/member/custom-kinds`, {
      method: 'POST',
      body: JSON.stringify({ name, words }),
    }),

  addPresetKind: (guildId: string, key: string) =>
    request<MemberProfile>(
      `/api/servers/${encodeURIComponent(guildId)}/member/custom-kinds/presets/${encodeURIComponent(key)}`,
      { method: 'POST' }
    ),

  removeCustomKind: (guildId: string, kindId: string) =>
    request<MemberProfile>(
      `/api/servers/${encodeURIComponent(guildId)}/member/custom-kinds/${encodeURIComponent(kindId)}`,
      { method: 'DELETE' }
    ),

  saveNotifications: (
    guildId: string,
    body: {
      deliveryMode: string;
      digestTime: string;
      quietHours: string;
      timezone: string;
      hourlyCap: string;
      skipNativePings?: boolean;
      ageRestrictedOptIn?: boolean;
    },
    previous?: Enrollment | null
  ) =>
    request<Enrollment>(`/api/servers/${encodeURIComponent(guildId)}/member/notifications`, {
      method: 'PUT',
      body: JSON.stringify({ ...body, previous: previous ?? undefined }),
    }),

  proposeRule: (guildId: string, description: string) =>
    request<CustomRule>(`/api/servers/${encodeURIComponent(guildId)}/member/rules/propose`, {
      method: 'POST',
      body: JSON.stringify({ description }),
    }),

  addRule: (
    guildId: string,
    body: {
      name: string;
      phrases: string[];
      allPhrases: boolean;
      topics: string[];
      eventTypes: string[];
      channelIds: string[];
      action: 'NOTIFY' | 'IMPORTANT' | 'DIGEST' | 'NEVER';
    }
  ) =>
    request<CustomRule>(`/api/servers/${encodeURIComponent(guildId)}/member/rules`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),

  removeRule: (guildId: string, ruleId: string) =>
    request<void>(`/api/servers/${encodeURIComponent(guildId)}/member/rules/${encodeURIComponent(ruleId)}`, {
      method: 'DELETE',
    }),

  inbox: (guildId: string, page = 0) =>
    request<InboxPageResponse>(`/api/servers/${encodeURIComponent(guildId)}/member/inbox?page=${page}`),

  submitFeedback: (guildId: string, decisionId: string, useful: boolean, reason: string | null) =>
    request<FeedbackResult>(
      `/api/servers/${encodeURIComponent(guildId)}/member/inbox/${encodeURIComponent(decisionId)}/feedback`,
      {
        method: 'POST',
        body: JSON.stringify({ useful, reason }),
      }
    ),

  undoFeedback: (guildId: string, decisionId: string) =>
    request<{ message: string }>(
      `/api/servers/${encodeURIComponent(guildId)}/member/inbox/${encodeURIComponent(decisionId)}/undo-feedback`,
      { method: 'POST' }
    ),

  applyFeedback: (guildId: string, decisionId: string, reason: string) =>
    request<{ message: string }>(
      `/api/servers/${encodeURIComponent(guildId)}/member/inbox/${encodeURIComponent(decisionId)}/apply-feedback`,
      {
        method: 'POST',
        body: JSON.stringify({ reason }),
      }
    ),

  // Admin / Server Owner endpoints
  adminWorkspace: (guildId: string) =>
    request<AdminWorkspace>(`/api/servers/${encodeURIComponent(guildId)}/admin`),

  updateAdminPolicy: (
    guildId: string,
    body: {
      version: number;
      intelligenceEnabled: boolean;
      allowDm: boolean;
      allowModel: boolean;
      confirmModelNotice: boolean;
      allChannels: boolean;
      excludePrivate: boolean;
      retentionDays: number;
      contentTtlHours: number;
      includedChannelIds: string[];
      excludedChannelIds: string[];
      sources: MessageSources;
    }
  ) =>
    request<AdminWorkspace>(`/api/servers/${encodeURIComponent(guildId)}/admin/policy`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),

  upsertServerTopic: (guildId: string, topicId: string, words: string) =>
    request<ServerTopic[]>(
      `/api/servers/${encodeURIComponent(guildId)}/admin/topics/${encodeURIComponent(topicId)}`,
      {
        method: 'PUT',
        body: JSON.stringify({ words }),
      }
    ),

  removeServerTopic: (guildId: string, topicId: string) =>
    request<ServerTopic[]>(
      `/api/servers/${encodeURIComponent(guildId)}/admin/topics/${encodeURIComponent(topicId)}`,
      { method: 'DELETE' }
    ),

  addShare: (guildId: string, channelId: string, roleId: string) =>
    request<ShareRule[]>(`/api/servers/${encodeURIComponent(guildId)}/admin/shares`, {
      method: 'POST',
      body: JSON.stringify({ channelId, roleId }),
    }),

  removeShare: (guildId: string, channelId: string, roleId: string) =>
    request<ShareRule[]>(
      `/api/servers/${encodeURIComponent(guildId)}/admin/shares/${encodeURIComponent(channelId)}/${encodeURIComponent(roleId)}`,
      { method: 'DELETE' }
    ),
};
