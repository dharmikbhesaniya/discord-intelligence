import type {
  AdminWorkspace,
  MessageSources,
  ServerTopic,
  ShareRule,
} from '../types';
import { request } from './client';

export const adminApi = {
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
