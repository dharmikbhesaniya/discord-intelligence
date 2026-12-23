import type {
  AuthState,
  EverywhereFilter,
  EverywhereResponse,
  FollowUpsResponse,
  ServerListResponse,
} from '../types';
import { request } from './client';

export const accountApi = {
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

  setReminder: (guildId: string, messageId: string, at: string) =>
    request<{ at: string }>(`/api/me/reminders/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, {
      method: 'PUT',
      body: JSON.stringify({ at }),
    }),

  cancelReminder: (guildId: string, messageId: string) =>
    request<void>(`/api/me/reminders/${encodeURIComponent(guildId)}/${encodeURIComponent(messageId)}`, { method: 'DELETE' }),
};
