import type { ChannelItem, RoleItem, ServerTopic } from './common';

export interface ShareRule {
  channelId: string;
  channelName: string;
  roleId: string;
  roleName: string;
}

export interface AuditEntry {
  id: number;
  actorId: string;
  action: string;
  details: string;
  at: string;
}

export interface AdminPolicy {
  version: number;
  intelligenceEnabled: boolean;
  allowDm: boolean;
  allowModel: boolean;
  allChannels: boolean;
  excludePrivate: boolean;
  contentTtlHours: number;
  retentionDays: number;
  includedChannelIds: string[];
  excludedChannelIds: string[];
  sources: MessageSources;
}

/** DEV-27: optional message sources, each off until an admin turns it on. */
export interface MessageSources {
  embeds: boolean;
  attachmentNames: boolean;
  forumTags: boolean;
  scheduledEvents: boolean;
  /** age-restricted (NSFW) channels; members must also turn them on for themselves */
  ageRestricted: boolean;
}

export interface AdminWorkspace {
  guildId: string;
  guildName: string;
  limitedMode: boolean;
  modelAvailable: boolean;
  modelNotice: string;
  /** DEV-17: whether each configured AI service really works */
  aiStatus?: string | null;
  optedInMembers: number;
  gatewayPingMs: number;
  connectedServers: number;
  uptimeSeconds: number;
  policy: AdminPolicy;
  channels: ChannelItem[];
  roles: RoleItem[];
  builtInTopics: string[];
  serverTopics: ServerTopic[];
  shares: ShareRule[];
  auditLog: AuditEntry[];
}
