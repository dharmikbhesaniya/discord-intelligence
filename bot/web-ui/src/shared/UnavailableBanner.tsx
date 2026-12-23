import { AlertTriangle } from 'lucide-react';
import type { UnavailableServer } from '../types';

/** Servers whose items can't be shown right now, each with the reason. Renders nothing when there are none. */
export function UnavailableBanner({ servers }: { servers: UnavailableServer[] }) {
  if (servers.length === 0) return null;
  return (
    <div className="banner banner-warning" role="status">
      <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
      <div className="stack-sm">
        {servers.map((u) => (
          <div key={u.guildId}>
            <strong>{u.guildName}:</strong> {u.message}
          </div>
        ))}
      </div>
    </div>
  );
}
