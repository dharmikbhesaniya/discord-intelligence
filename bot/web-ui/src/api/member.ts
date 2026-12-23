import type {
  CustomRule,
  Enrollment,
  FeedbackResult,
  InboxPageResponse,
  MemberProfile,
  MemberWorkspace,
  TemporaryInterest,
  TopicSaveResponse,
} from '../types';
import { request } from './client';

export const memberApi = {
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
};
