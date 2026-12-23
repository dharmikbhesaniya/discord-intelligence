export interface AuthUser {
  userId: string;
  username: string;
  avatarUrl: string | null;
  devSession: boolean;
}

export interface AuthState {
  authenticated: boolean;
  user: AuthUser | null;
  oauthConfigured: boolean;
  devLoginEnabled: boolean;
  botInviteUrl: string;
  discordConnected: boolean;
  limitedMode: boolean;
  modelAvailable: boolean;
}

export interface ActiveServerSummary {
  guildId: string;
  name: string;
  iconUrl: string | null;
  intelligenceEnabled: boolean;
  canManageServer: boolean;
  optedInMembers: number;
  enrollmentStatus: 'OPTED_IN' | 'PAUSED' | 'LEFT' | 'NOT_ENROLLED';
}

export interface InvitableServerSummary {
  guildId: string;
  name: string;
  iconUrl: string | null;
  inviteUrl: string;
}

export interface ServerListResponse {
  servers: ActiveServerSummary[];
  invitableServers: InvitableServerSummary[];
  botInviteUrl: string;
}

export interface OptionItem {
  id: string;
  label: string;
  description: string;
}

export interface ChannelItem {
  id: string;
  name: string;
  type: string;
  isPrivate: boolean;
  botHasAccess: boolean;
}

export interface RoleItem {
  id: string;
  name: string;
  colorRgb: number;
}

export interface ServerTopic {
  id: string;
  terms: string[];
}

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
