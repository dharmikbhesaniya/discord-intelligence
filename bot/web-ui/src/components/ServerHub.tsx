import { useState } from 'react';
import {
  CheckCircle2,
  ExternalLink,
  PauseCircle,
  PlusCircle,
  RefreshCw,
  Search,
  Server,
  Shield,
  Sliders,
  Inbox,
  ListChecks,
} from 'lucide-react';
import type { ServerListResponse } from '../types';
import { ServerAvatar } from '../shared/Ui';

export function ServerHub({
  data,
  loading,
  onRefresh,
  onNavigate,
}: {
  data: ServerListResponse | null;
  loading: boolean;
  onRefresh: () => void;
  onNavigate: (path: string) => void;
}) {
  const [filter, setFilter] = useState('');

  const query = filter.trim().toLowerCase();
  const active = (data?.servers ?? []).filter((s) => s.name.toLowerCase().includes(query));
  const invitable = (data?.invitableServers ?? []).filter((s) => s.name.toLowerCase().includes(query));

  return (
    <div className="stack-lg">
      <div className="row-between">
        <div className="stack-sm" style={{ gap: 4 }}>
          <h1>Your Discord Servers</h1>
          <p className="muted">
            Select a server to configure your personal notifications, update server policy, or add the bot to a new server.
          </p>
        </div>

        <div className="row">
          <button type="button" className="btn" onClick={() => onNavigate('/follow-ups')}>
            <ListChecks size={15} />
            Follow-ups
          </button>
          <button type="button" className="btn" onClick={() => onNavigate('/inbox')}>
            <Inbox size={15} />
            All servers inbox
          </button>
          <button type="button" className="btn" onClick={onRefresh} disabled={loading}>
            <RefreshCw size={15} />
            {loading ? 'Refreshing…' : 'Refresh Servers'}
          </button>
          {data?.botInviteUrl && (
            <a
              href={data.botInviteUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="btn btn-primary"
            >
              <PlusCircle size={15} />
              Add Bot to Server
              <ExternalLink size={13} />
            </a>
          )}
        </div>
      </div>

      {((data?.servers.length ?? 0) + (data?.invitableServers.length ?? 0) > 4 || filter) && (
        <div style={{ maxWidth: 360, position: 'relative' }}>
          <Search
            size={15}
            style={{ position: 'absolute', left: 12, top: 12, color: 'var(--text-subtle)' }}
          />
          <input
            type="search"
            aria-label="Filter servers"
            className="input"
            style={{ paddingLeft: 34 }}
            placeholder="Filter servers by name…"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
          />
        </div>
      )}

      <section className="stack-md">
        <div className="row-between">
          <h2>Active Servers ({active.length})</h2>
        </div>

        {active.length === 0 ? (
          <div className="card stack-sm">
            <h3>No active servers found</h3>
            <p className="muted" style={{ fontSize: 14 }}>
              You are not currently in any server where Attention Bot is active
              {query ? ` matching “${filter}”` : ''}. Add the bot to a server you manage below, then click{' '}
              <strong>Refresh Servers</strong>.
            </p>
          </div>
        ) : (
          <div className="grid-2">
            {active.map((srv) => (
              <div key={srv.guildId} className="card stack-md">
                <div className="row-between" style={{ alignItems: 'flex-start' }}>
                  <div className="row">
                    <ServerAvatar name={srv.name} iconUrl={srv.iconUrl} />
                    <div className="stack-sm" style={{ gap: 3 }}>
                      <h3>{srv.name}</h3>
                      <span className="subtle">
                        {srv.optedInMembers} opted-in {srv.optedInMembers === 1 ? 'member' : 'members'}
                      </span>
                    </div>
                  </div>
                  <div className="row" style={{ gap: 6 }}>
                    <span className={`badge ${srv.intelligenceEnabled ? 'badge-success' : 'badge-warning'}`}>
                      {srv.intelligenceEnabled ? (
                        <>
                          <CheckCircle2 size={12} /> Intelligence On
                        </>
                      ) : (
                        <>
                          <PauseCircle size={12} /> Server Paused
                        </>
                      )}
                    </span>
                    <EnrollmentBadge status={srv.enrollmentStatus} />
                  </div>
                </div>

                <div className="row" style={{ paddingTop: 4 }}>
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => onNavigate(`/servers/${srv.guildId}/member`)}
                  >
                    <Sliders size={15} />
                    Configure My Alerts
                  </button>
                  {srv.canManageServer && (
                    <button
                      type="button"
                      className="btn"
                      onClick={() => onNavigate(`/servers/${srv.guildId}/admin`)}
                    >
                      <Shield size={15} />
                      Server Settings
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="stack-md">
        <div className="stack-sm" style={{ gap: 2 }}>
          <h2>Add Bot to Your Servers ({invitable.length})</h2>
          <p className="subtle">
            Servers from your Discord account where you hold Owner, Administrator, or Manage Server permission.
            After inviting the bot in Discord, return here and click <strong>Refresh Servers</strong>.
          </p>
        </div>

        {invitable.length === 0 ? (
          <div className="card-subtle row-between">
            <span className="muted" style={{ fontSize: 14 }}>
              No additional manageable servers detected in this session.
            </span>
            {data?.botInviteUrl && (
              <a
                href={data.botInviteUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="btn btn-sm"
              >
                <Server size={14} />
                Open Discord Invite
                <ExternalLink size={13} />
              </a>
            )}
          </div>
        ) : (
          <div className="grid-3">
            {invitable.map((srv) => (
              <div key={srv.guildId} className="card-subtle stack-md">
                <div className="row">
                  <ServerAvatar name={srv.name} iconUrl={srv.iconUrl} />
                  <div className="stack-sm" style={{ gap: 2, minWidth: 0 }}>
                    <strong style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {srv.name}
                    </strong>
                    <span className="subtle">Bot not installed</span>
                  </div>
                </div>
                <div>
                  <a
                    href={srv.inviteUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="btn btn-sm"
                    style={{ width: '100%' }}
                  >
                    <PlusCircle size={14} />
                    Add Bot to {srv.name}
                    <ExternalLink size={13} />
                  </a>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}

function EnrollmentBadge({ status }: { status: string }) {
  if (status === 'OPTED_IN') {
    return <span className="badge badge-accent">Opted In</span>;
  }
  if (status === 'PAUSED') {
    return <span className="badge badge-warning">Your Alerts Paused</span>;
  }
  return <span className="badge">Not Enrolled</span>;
}
