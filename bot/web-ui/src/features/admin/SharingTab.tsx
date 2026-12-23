import { Plus, Trash2 } from 'lucide-react';
import { api } from '../../api';
import type { AdminTabProps } from './useAdminWorkspace';

/** Urgent-only alert summaries shared with a role. */
export function SharingTab({ a, ws, guildId, onNotify }: AdminTabProps) {
  const {
    setWs, busy, shareChannelId, setShareChannelId, shareRoleId, setShareRoleId, runAction,
  } = a;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div>
          <h2>Share Urgent Alerts with a Role</h2>
          <p className="subtle">
            Allows opted-in members with a specific role to receive urgent-only summaries (no message text, no
            jump link) when an outage or security alert occurs in a restricted channel. Sharing with @everyone is
            blocked.
          </p>
        </div>

        <div className="grid-2">
          <div className="field">
            <label htmlFor="share-channel">Source Channel</label>
            <select
              id="share-channel"
              className="select"
              value={shareChannelId}
              onChange={(e) => setShareChannelId(e.target.value)}
            >
              {ws.channels.map((ch) => (
                <option key={ch.id} value={ch.id}>
                  #{ch.name} {ch.isPrivate ? '(Private)' : ''}
                </option>
              ))}
            </select>
          </div>

          <div className="field">
            <label htmlFor="share-role">Target Role</label>
            <select
              id="share-role"
              className="select"
              value={shareRoleId}
              onChange={(e) => setShareRoleId(e.target.value)}
            >
              {ws.roles.map((r) => (
                <option key={r.id} value={r.id}>
                  @{r.name}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy || !shareChannelId || !shareRoleId || ws.shares.length >= 25}
            onClick={() =>
              runAction(async () => {
                const updated = await api.addShare(guildId, shareChannelId, shareRoleId);
                setWs((prev) => (prev ? { ...prev, shares: updated } : prev));
                onNotify('success', 'Urgent alert sharing rule added.');
              })
            }
          >
            <Plus size={15} /> Add Sharing Rule
          </button>
        </div>
      </section>

      <section className="card stack-md">
        <h2>Active Sharing Rules ({ws.shares.length} / 25)</h2>
        {ws.shares.length === 0 ? (
          <p className="subtle">No role alert sharing rules configured.</p>
        ) : (
          <div className="stack-sm">
            {ws.shares.map((s) => (
              <div key={`${s.channelId}-${s.roleId}`} className="card-subtle row-between">
                <div className="row">
                  <span className="badge">#{s.channelName}</span>
                  <span className="subtle">urgent summaries →</span>
                  <span className="badge badge-accent">@{s.roleName}</span>
                </div>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  disabled={busy}
                  onClick={() =>
                    runAction(async () => {
                      const updated = await api.removeShare(guildId, s.channelId, s.roleId);
                      setWs((prev) => (prev ? { ...prev, shares: updated } : prev));
                      onNotify('info', 'Sharing rule removed.');
                    })
                  }
                >
                  <Trash2 size={14} /> Remove
                </button>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
