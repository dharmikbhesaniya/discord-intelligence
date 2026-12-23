import type { ChannelItem, OptionItem, ServerTopic } from './common';

export interface CustomRule {
  id: string | null;
  name: string;
  phrases: string[];
  allPhrases: boolean;
  topics: string[];
  eventTypes: string[];
  channelIds: string[];
  action: 'NOTIFY' | 'IMPORTANT' | 'DIGEST' | 'NEVER';
  description: string;
  /** true when the optional AI drafted it from the member's words */
  aiDrafted?: boolean;
  /** DEV-14: what would silently overrule this rule, or be silenced by it */
  warnings?: string[];
}

export interface Enrollment {
  status: 'OPTED_IN' | 'PAUSED' | 'LEFT';
  consentVersion: number;
  deliveryMode: string;
  digestTime: string;
  timezone: string;
  quietStart: string;
  quietEnd: string;
  hourlyCap: number;
  dmAvailable: boolean;
  /** true (default): no bot DM when Discord already pinged you for a mention */
  skipNativePings: boolean;
  /** this member hears about age-restricted (NSFW) channels (off by default; the server must allow them too) */
  ageRestrictedOptIn: boolean;
}

export interface MemberProfile {
  topics: string[];
  mutedTopics: string[];
  keywords: string[];
  alwaysKeywords: string[];
  highChannelIds: string[];
  ignoredChannelIds: string[];
  eventTypes: string[];
  rules: CustomRule[];
  customKinds: CustomKind[];
}

/** A member's own kind of message: a name and the words that mean it. */
export interface CustomKind {
  id: string;
  name: string;
  phrases: string[];
  following: boolean;
}

export interface MemberWorkspace {
  guildId: string;
  guildName: string;
  guildIconUrl: string | null;
  intelligenceEnabled: boolean;
  allowDm: boolean;
  limitedMode: boolean;
  canManageServer: boolean;
  requiredConsentVersion: number;
  consentNotice: string;
  enrollment: Enrollment | null;
  profile: MemberProfile;
  visibleChannels: ChannelItem[];
  builtInTopics: string[];
  serverTopics: ServerTopic[];
  eventTypeOptions: OptionItem[];
  deliveryModeOptions: OptionItem[];
  feedbackReasonOptions: OptionItem[];
  /** DEV-11: ready-made kinds a member can add in one click. */
  kindPresets: KindPreset[];
  /** DEV-28: rule or kind id → ISO time it matches again */
  snoozedUntil: Record<string, string>;
  temporary: TemporaryInterest[];
  /** DEV-31: guided starting points; they only pre-fill the opt-in form */
  setupTemplates: SetupTemplate[];
}

export interface KindPreset {
  key: string;
  name: string;
  words: string[];
}

export interface TopicSaveResponse {
  warning: string | null;
  watchedTopics: string[];
  mutedTopics: string[];
}

export interface InboxItem {
  decisionId: string;
  eventType: string;
  outcome: string;
  score: string;
  text: string | null;
  channelId: string;
  channelName: string;
  jumpUrl: string;
  createdAt: string;
  explanation: string;
  reasons: string[];
}

export interface InboxPageResponse {
  page: number;
  hasMore: boolean;
  items: InboxItem[];
}

export interface FeedbackResult {
  suggestionDescription: string | null;
  reason: string | null;
}

/** DEV-28: a topic or keyword followed until a date. */
export interface TemporaryInterest {
  id: string;
  type: 'TOPIC' | 'KEYWORD';
  value: string;
  until: string;
}

/** DEV-31 */
export interface SetupTemplate {
  id: string;
  name: string;
  description: string;
  topics: string[];
  eventTypes: string[];
  deliveryMode: string;
}
