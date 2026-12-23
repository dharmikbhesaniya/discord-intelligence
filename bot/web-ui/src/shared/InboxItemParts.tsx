import { ExternalLink } from 'lucide-react';

/** The pieces every inbox-style item card shares: the message text, the Discord link and the "why" explanation. */

export function MessagePreview({ text }: { text: string | null }) {
  return (
    <p style={{ fontSize: 14.5 }}>
      {text ?? <span className="subtle">(Message preview expired per server retention policy.)</span>}
    </p>
  );
}

export function OpenInDiscord({ href }: { href: string }) {
  return (
    <a href={href} target="_blank" rel="noopener noreferrer" className="btn btn-sm">
      Open in Discord <ExternalLink size={13} />
    </a>
  );
}

export function WhyExplanation({ text, preWrap = false }: { text: string; preWrap?: boolean }) {
  return (
    <div className="banner banner-info" style={{ flexDirection: 'column', gap: 6 }}>
      <strong>Explanation</strong>
      <span style={preWrap ? { whiteSpace: 'pre-wrap' } : undefined}>{text}</span>
    </div>
  );
}
