import React from 'react';

/** A large selectable card (one of several choices), highlighted when selected. */
export function OptionCard({
  selected,
  onClick,
  children,
}: {
  selected: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      className="card-subtle"
      style={{
        textAlign: 'left',
        cursor: 'pointer',
        borderColor: selected ? 'var(--accent)' : 'var(--border)',
        background: selected ? 'var(--accent-soft)' : 'var(--bg-elevated)',
      }}
      onClick={onClick}
    >
      {children}
    </button>
  );
}
