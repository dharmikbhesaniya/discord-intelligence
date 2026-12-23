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
