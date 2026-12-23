import { Hash } from 'lucide-react';
import type { ChannelItem } from '../types';

/** A channel's name with its type, privacy and whether the bot can see it. */
export function ChannelLabel({ channel: ch }: { channel: ChannelItem }) {
  return (
    <div className="row">
      <Hash size={15} color="var(--text-subtle)" />
      <strong>{ch.name}</strong>
      <span className="badge">{ch.type}</span>
      {ch.isPrivate && <span className="badge">Private</span>}
      {!ch.botHasAccess && (
        <span className="badge badge-warning">Bot lacks View Channel</span>
      )}
    </div>
  );
}
