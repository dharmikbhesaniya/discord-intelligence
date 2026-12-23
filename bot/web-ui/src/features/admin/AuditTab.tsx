import { Activity } from 'lucide-react';
import { formatRelativeTime } from '../../shared/Ui';
import type { AdminTabProps } from './useAdminWorkspace';

/** The latest configuration changes (IDs and counts only). */
export function AuditTab({ ws }: AdminTabProps) {
  return (
    <section className="card stack-md">
      <div className="row">
        <Activity size={18} color="#8ea1ff" />
        <div>
          <h2>Configuration Audit Log (Latest 25)</h2>
          <p className="subtle">Records configuration actions with IDs and counts only; message text is never logged.</p>
        </div>
      </div>

      {ws.auditLog.length === 0 ? (
        <p className="subtle">No audit entries recorded yet.</p>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Time</th>
                <th>Action</th>
                <th>Actor ID</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {ws.auditLog.map((entry) => (
                <tr key={entry.id}>
                  <td style={{ whiteSpace: 'nowrap' }}>{formatRelativeTime(entry.at)}</td>
                  <td>
                    <span className="badge">{entry.action}</span>
                  </td>
                  <td className="mono">{entry.actorId}</td>
                  <td className="mono">{entry.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
