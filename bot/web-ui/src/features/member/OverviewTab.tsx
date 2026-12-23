import { PauseCircle, PlayCircle, Trash2 } from 'lucide-react';
import { api } from '../../api';
import type { MemberTabProps } from './useMemberWorkspace';

/** Enrollment status, pause/resume, counts, and the "forget my data" button. */
export function OverviewTab({ m, ws, guildId, onNotify, onServersChanged }: MemberTabProps) {
  const {
    setForgetOpen, busy, loadWorkspace, handleAction,
  } = m;
  return (
    <div className="stack-lg">
      <div className="card stack-md">
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 4 }}>
            <div className="row">
              <h2>Enrollment Status</h2>
              <span
                className={`badge ${
                  ws.enrollment?.status === 'OPTED_IN' ? 'badge-success' : 'badge-warning'
                }`}
              >
                {ws.enrollment?.status === 'OPTED_IN' ? 'Active (Opted In)' : 'Paused'}
              </span>
            </div>
            <p className="subtle">
              Delivery mode: <strong>{ws.enrollment?.deliveryMode}</strong> · Timezone:{' '}
              <strong>{ws.enrollment?.timezone}</strong> · Hourly cap:{' '}
              <strong>{ws.enrollment?.hourlyCap}</strong>
            </p>
          </div>

          <div className="row">
            {ws.enrollment?.status === 'OPTED_IN' ? (
              <button
                type="button"
                className="btn"
                disabled={busy}
                onClick={() =>
                  handleAction(async () => {
                    await api.pause(guildId);
                    onNotify('info', 'Personal notifications paused.');
                    await loadWorkspace();
                    onServersChanged();
                  })
                }
              >
                <PauseCircle size={15} /> Pause Alerts
              </button>
            ) : (
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy}
                onClick={() =>
                  handleAction(async () => {
                    await api.resume(guildId);
                    onNotify('success', 'Personal notifications resumed.');
                    await loadWorkspace();
                    onServersChanged();
                  })
                }
              >
                <PlayCircle size={15} /> Resume Alerts
              </button>
            )}
          </div>
        </div>

        <hr className="divider" />

        <div className="grid-4">
          <StatBox label="Watched Topics" value={ws.profile.topics.length} sub={`${ws.profile.mutedTopics.length} muted`} />
          <StatBox
            label="Keywords"
            value={ws.profile.keywords.length + ws.profile.alwaysKeywords.length}
            sub={`${ws.profile.alwaysKeywords.length} always-notify`}
          />
          <StatBox
            label="Channel Overrides"
            value={ws.profile.highChannelIds.length + ws.profile.ignoredChannelIds.length}
            sub={`${ws.profile.highChannelIds.length} important · ${ws.profile.ignoredChannelIds.length} ignored`}
          />
          <StatBox label="Custom Rules" value={ws.profile.rules.length} sub="Up to 20 allowed" />
        </div>
      </div>

      <div className="card stack-md" style={{ borderColor: 'rgba(239, 68, 68, 0.35)' }}>
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 4 }}>
            <h3>Delete All Personal Data in {ws.guildName}</h3>
            <p className="subtle">
              Removes your enrollment, topics, keywords, channel settings, custom rules, notification
              decisions, and feedback in this server. This cannot be undone.
            </p>
          </div>
          <button
            type="button"
            className="btn btn-danger"
            disabled={busy}
            onClick={() => setForgetOpen(true)}
          >
            <Trash2 size={15} /> Forget My Data
          </button>
        </div>
      </div>
    </div>
  );
}

function StatBox({ label, value, sub }: { label: string; value: number; sub: string }) {
  return (
    <div className="card-subtle stack-sm" style={{ gap: 2 }}>
      <span className="subtle">{label}</span>
      <strong style={{ fontSize: 22 }}>{value}</strong>
      <span className="subtle">{sub}</span>
    </div>
  );
}
