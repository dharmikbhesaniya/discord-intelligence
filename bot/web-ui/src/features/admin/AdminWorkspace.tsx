import { AlertTriangle, ArrowLeft, FileText, Share2, Shield, Sliders, Tag } from 'lucide-react';
import { TabButton } from '../../shared/TabButton';
import { formatDuration, ServerAvatar } from '../../shared/Ui';
import { AuditTab } from './AuditTab';
import { PolicyTab } from './PolicyTab';
import { SharingTab } from './SharingTab';
import { TopicsTab } from './TopicsTab';
import { useAdminWorkspace } from './useAdminWorkspace';

export function AdminWorkspace({
  guildId,
  onNavigate,
  onNotify,
  onServersChanged,
}: {
  guildId: string;
  onNavigate: (path: string) => void;
  onNotify: (kind: 'success' | 'error' | 'info' | 'warning', text: string) => void;
  onServersChanged: () => void;
}) {
  const a = useAdminWorkspace(guildId, onNotify);
  const { ws, loading, loadError, tab, setTab } = a;

  if (loading) {
    return <div className="card">Loading server owner settings…</div>;
  }

  if (loadError || !ws) {
    return (
      <div className="card stack-md">
        <div className="banner banner-danger">
          <AlertTriangle size={18} />
          <span>{loadError ?? 'Server settings unavailable.'}</span>
        </div>
        <div>
          <button type="button" className="btn" onClick={() => onNavigate(`/servers/${guildId}/member`)}>
            <ArrowLeft size={15} /> Go to Personal Settings
          </button>
        </div>
      </div>
    );
  }

  const tabProps = { a, ws, guildId, onNotify, onServersChanged };

  return (
    <div className="stack-lg">
      {/* Server Owner Header + Live Telemetry */}
      <div className="card stack-md">
        <div className="row-between">
          <div className="row">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => onNavigate('/')}>
              <ArrowLeft size={15} /> Servers
            </button>
            <ServerAvatar name={ws.guildName} />
            <div className="stack-sm" style={{ gap: 2 }}>
              <div className="row">
                <h1 style={{ fontSize: 22 }}>{ws.guildName}</h1>
                <span className="badge badge-success">
                  <Shield size={12} /> Manage Server
                </span>
                <span className="badge">Policy v{ws.policy.version}</span>
              </div>
              <span className="subtle">
                Server-wide configuration, channel scope, custom vocabulary, and role alert sharing
              </span>
            </div>
          </div>

          <button
            type="button"
            className="btn"
            onClick={() => onNavigate(`/servers/${guildId}/member`)}
          >
            <Sliders size={15} /> My Personal Alerts
          </button>
        </div>

        <div className="grid-4">
          <TelemetryCard label="Opted-In Members" value={String(ws.optedInMembers)} />
          <TelemetryCard
            label="Gateway Ping"
            value={ws.gatewayPingMs >= 0 ? `${ws.gatewayPingMs} ms` : 'Offline'}
          />
          <TelemetryCard label="Connected Servers" value={String(ws.connectedServers)} />
          <TelemetryCard label="Bot Uptime" value={formatDuration(ws.uptimeSeconds)} />
        </div>

        {ws.aiStatus && (
          <div className={`banner ${ws.aiStatus.includes('rejected') || ws.aiStatus.includes('unreachable') ? 'banner-warning' : 'banner-info'}`}>
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>AI services:</strong> {ws.aiStatus}
            </div>
          </div>
        )}

        {ws.limitedMode && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Limited mode:</strong> Message Content intent is off on this bot host. Only messages
              mentioning the bot or shared via <em>Track this</em> provide text.
            </div>
          </div>
        )}
      </div>

      {/* Tabs */}
      <div className="tabs" role="tablist">
        <TabButton active={tab === 'policy'} onClick={() => setTab('policy')} icon={<Shield size={15} />}>
          Policy &amp; Channels
        </TabButton>
        <TabButton active={tab === 'topics'} onClick={() => setTab('topics')} icon={<Tag size={15} />}>
          Server Topics ({ws.serverTopics.length})
        </TabButton>
        <TabButton active={tab === 'sharing'} onClick={() => setTab('sharing')} icon={<Share2 size={15} />}>
          Role Alert Sharing ({ws.shares.length})
        </TabButton>
        <TabButton active={tab === 'audit'} onClick={() => setTab('audit')} icon={<FileText size={15} />}>
          Audit Log
        </TabButton>
      </div>

      {tab === 'policy' && <PolicyTab {...tabProps} />}
      {tab === 'topics' && <TopicsTab {...tabProps} />}
      {tab === 'sharing' && <SharingTab {...tabProps} />}
      {tab === 'audit' && <AuditTab {...tabProps} />}
    </div>
  );
}

function TelemetryCard({ label, value }: { label: string; value: string }) {
  return (
    <div className="card-subtle stack-sm" style={{ gap: 2 }}>
      <span className="subtle">{label}</span>
      <strong style={{ fontSize: 20 }}>{value}</strong>
    </div>
  );
}
