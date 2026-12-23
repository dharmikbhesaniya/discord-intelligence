import type { OptionItem } from './common';
import type { InboxItem } from './member';

// DEV-25: the inbox across all of a member's servers.
export interface EverywhereItem {
  guildId: string;
  guildName: string;
  messageId: string;
  item: InboxItem;
  /** DEV-29 */
  saved: boolean;
}

export interface UnavailableServer {
  guildId: string;
  guildName: string;
  reason: 'LEFT' | 'BOT_REMOVED' | 'NOT_A_MEMBER';
  message: string;
}

export interface EverywhereResponse {
  page: number;
  hasMore: boolean;
  items: EverywhereItem[];
  unavailable: UnavailableServer[];
  servers: { guildId: string; name: string }[];
  kinds: OptionItem[];
  combineDigests: boolean;
}

export interface EverywhereFilter {
  server: string;
  kind: string;
  outcome: string;
  days: number;
  /** DEV-29: search words, a topic, and saved items only */
  q: string;
  topic: string;
  saved: boolean;
}

// DEV-26: follow-ups and incident timelines.
export interface FollowUp {
  guildId: string;
  guildName: string;
  messageId: string;
  eventType: string;
  kinds: ('ASKS_YOU' | 'DEADLINE' | 'ACTION' | 'CHANGE')[];
  evidence: string[];
  state: 'OPEN' | 'DONE' | 'DISMISSED';
  text: string | null;
  channelName: string;
  jumpUrl: string;
  createdAt: string;
  /** DEV-28: when the member asked to be reminded (ISO), or null */
  reminderAt: string | null;
}

export interface TimelineEntry {
  label: 'reported' | 'update' | 'fixed';
  text: string | null;
  channelName: string;
  jumpUrl: string;
  at: string;
}

export interface Timeline {
  guildId: string;
  guildName: string;
  eventType: string;
  state: string;
  confirmedBy: number | null;
  entries: TimelineEntry[];
}

export interface FollowUpsResponse {
  items: FollowUp[];
  incidents: Timeline[];
  unavailable: UnavailableServer[];
}
