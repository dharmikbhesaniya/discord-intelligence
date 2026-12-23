import React from 'react';
import { AlertTriangle, CheckCircle2, Info, X, XCircle } from 'lucide-react';

export interface ToastMessage {
  id: number;
  kind: 'success' | 'error' | 'info' | 'warning';
  text: string;
}

export function ToastRegion({
  toasts,
  onDismiss,
}: {
  toasts: ToastMessage[];
  onDismiss: (id: number) => void;
}) {
  // DEV-31: the live region is always present, so screen readers announce a message the moment it appears.
  return (
    <div className="toast-region" aria-live="polite" aria-atomic="false">
      {toasts.map((t) => (
        <div key={t.id} className={`toast banner-${t.kind}`} role="status">
          <div className="row" style={{ alignItems: 'flex-start', flexWrap: 'nowrap' }}>
            {t.kind === 'success' && <CheckCircle2 size={18} style={{ flexShrink: 0, marginTop: 2 }} />}
            {t.kind === 'error' && <XCircle size={18} style={{ flexShrink: 0, marginTop: 2 }} />}
            {t.kind === 'warning' && <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />}
            {t.kind === 'info' && <Info size={18} style={{ flexShrink: 0, marginTop: 2 }} />}
            <span>{t.text}</span>
          </div>
          <button
            type="button"
            className="btn-ghost btn-sm"
            aria-label="Dismiss message"
            onClick={() => onDismiss(t.id)}
            style={{ padding: 2 }}
          >
            <X size={15} />
          </button>
        </div>
      ))}
    </div>
  );
}

export function SwitchRow({
  label,
  description,
  checked,
  disabled,
  onChange,
}: {
  label: string;
  description: string;
  checked: boolean;
  disabled?: boolean;
  onChange: (next: boolean) => void;
}) {
  return (
    <div className="switch-row">
      <div className="stack-sm" style={{ gap: 4 }}>
        <strong>{label}</strong>
        <span className="subtle">{description}</span>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        disabled={disabled}
        className="switch"
        onClick={() => onChange(!checked)}
      >
        <span className="switch-knob" />
      </button>
    </div>
  );
}

export function ServerAvatar({ name, iconUrl }: { name: string; iconUrl?: string | null }) {
  if (iconUrl) {
    return <img src={iconUrl} alt="" className="avatar avatar-lg" />;
  }
  const initials = name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase() ?? '')
    .join('') || 'S';
  return <div className="avatar avatar-lg">{initials}</div>;
}

export function ConfirmModal({
  open,
  title,
  body,
  confirmLabel,
  danger,
  busy,
  onConfirm,
  onCancel,
}: {
  open: boolean;
  title: string;
  body: React.ReactNode;
  confirmLabel: string;
  danger?: boolean;
  busy?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  if (!open) return null;
  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="modal-title">
      <div className="modal stack-md">
        <h2 id="modal-title">{title}</h2>
        <div className="muted" style={{ fontSize: 14 }}>
          {body}
        </div>
        <div className="row" style={{ justifyContent: 'flex-end' }}>
          <button type="button" className="btn" onClick={onCancel} disabled={busy}>
            Cancel
          </button>
          <button
            type="button"
            className={`btn ${danger ? 'btn-danger' : 'btn-primary'}`}
            onClick={onConfirm}
            disabled={busy}
          >
            {busy ? 'Working…' : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}

export function formatRelativeTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function formatDuration(seconds: number): string {
  if (seconds < 60) return `${seconds}s`;
  const mins = Math.floor(seconds / 60);
  if (mins < 60) return `${mins}m`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs}h ${mins % 60}m`;
  const days = Math.floor(hrs / 24);
  return `${days}d ${hrs % 24}h`;
}
