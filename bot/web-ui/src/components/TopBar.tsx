import { BellRing, ExternalLink, LogOut, Server, Shield, User } from 'lucide-react';
import type { ActiveServerSummary, AuthState } from '../types';

export function TopBar({
  auth,
  servers,
  currentGuildId,
  currentMode,
  onNavigate,
  onLogout,
}: {
  auth: AuthState;
  servers: ActiveServerSummary[];
  currentGuildId: string | null;
  currentMode: 'hub' | 'member' | 'admin' | 'inbox' | 'follow-ups';
  onNavigate: (path: string) => void;
  onLogout: () => void;
}) {
  const currentServer = servers.find((s) => s.guildId === currentGuildId) ?? null;

  return (
    <header className="topbar">
      <div className="topbar-inner">
        <div className="topbar-left">
          <button type="button" className="brand" onClick={() => onNavigate('/')}>
            <span className="brand-mark">
              <BellRing size={18} />
            </span>
            <span>Attention Bot</span>
          </button>

          <span className={`badge ${auth.discordConnected ? 'badge-success' : 'badge-warning'}`}>
            {auth.discordConnected ? 'Discord Connected' : 'Discord Offline'}
          </span>

          {auth.limitedMode && (
            <span className="badge badge-warning" title="Message Content Intent is disabled">
              Limited Mode
            </span>
          )}

          {auth.authenticated && servers.length > 0 && (
            <select
              aria-label="Switch server"
              className="select"
              style={{ width: 'auto', minWidth: 190, padding: '6px 10px' }}
              value={currentGuildId ?? ''}
              onChange={(e) => {
                const gid = e.target.value;
                if (!gid) {
                  onNavigate('/');
                } else {
                  const target = servers.find((s) => s.guildId === gid);
                  const mode = currentMode === 'admin' && target?.canManageServer ? 'admin' : 'member';
                  onNavigate(`/servers/${gid}/${mode}`);
                }
              }}
            >
              <option value="">All servers…</option>
              {servers.map((s) => (
                <option key={s.guildId} value={s.guildId}>
                  {s.name}
                </option>
              ))}
            </select>
          )}

          {auth.authenticated && currentServer && (
            <div className="segmented" role="navigation" aria-label="Workspace mode">
              <button
                type="button"
                className={currentMode === 'member' ? 'active' : ''}
                onClick={() => onNavigate(`/servers/${currentServer.guildId}/member`)}
              >
                <span className="row" style={{ gap: 5 }}>
                  <User size={13} /> My Alerts
                </span>
              </button>
              {currentServer.canManageServer && (
                <button
                  type="button"
                  className={currentMode === 'admin' ? 'active' : ''}
                  onClick={() => onNavigate(`/servers/${currentServer.guildId}/admin`)}
                >
                  <span className="row" style={{ gap: 5 }}>
                    <Shield size={13} /> Server Settings
                  </span>
                </button>
              )}
            </div>
          )}
        </div>

        <div className="topbar-right">
          {auth.botInviteUrl && (
            <a
              href={auth.botInviteUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="btn btn-sm"
            >
              <Server size={14} />
              Add Bot to Server
              <ExternalLink size={13} />
            </a>
          )}

          {auth.authenticated && auth.user && (
            <div className="row" style={{ gap: 8 }}>
              <div className="row" style={{ gap: 8 }}>
                {auth.user.avatarUrl ? (
                  <img src={auth.user.avatarUrl} alt="" className="avatar" style={{ width: 30, height: 30 }} />
                ) : (
                  <div className="avatar" style={{ width: 30, height: 30, fontSize: 13 }}>
                    {auth.user.username.slice(0, 1).toUpperCase()}
                  </div>
                )}
                <span style={{ fontSize: 13.5, fontWeight: 600 }}>{auth.user.username}</span>
                {auth.user.devSession && <span className="badge badge-warning">Local Dev</span>}
              </div>
              <button type="button" className="btn btn-ghost btn-sm" onClick={onLogout}>
                <LogOut size={14} />
                Sign out
              </button>
            </div>
          )}
        </div>
      </div>
    </header>
  );
}
