import React, { useState } from 'react';
import {
  AlertTriangle,
  Bell,
  ExternalLink,
  Lock,
  LogIn,
  Server,
  ShieldCheck,
  Sliders,
} from 'lucide-react';
import type { AuthState } from '../types';

const AUTH_ERROR_MESSAGES: Record<string, string> = {
  cancelled: 'Discord sign-in was cancelled before completion.',
  invalid_state: 'The sign-in session check expired. Please try signing in again.',
  exchange_failed: 'Could not complete Discord sign-in. Verify OAuth2 settings and try again.',
};

export function LandingPage({
  auth,
  authError,
  onDevLogin,
}: {
  auth: AuthState;
  authError: string | null;
  onDevLogin: (userId: string, username: string) => Promise<void>;
}) {
  const [devUserId, setDevUserId] = useState('');
  const [devUsername, setDevUsername] = useState('');
  const [busy, setBusy] = useState(false);

  async function submitDev(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      await onDevLogin(devUserId, devUsername);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="stack-lg">
      {authError && (
        <div className="banner banner-danger" role="alert">
          <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
          <div>{AUTH_ERROR_MESSAGES[authError] ?? 'Sign-in could not be completed.'}</div>
        </div>
      )}

      <section className="card stack-md" style={{ padding: 28 }}>
        <div className="row" style={{ gap: 8 }}>
          <span className="badge badge-accent">Permission-Aware Discord Intelligence</span>
          {auth.modelAvailable && <span className="badge">Optional AI Classification Available</span>}
        </div>
        <h1>Server and personal alert controls for Discord</h1>
        <p className="muted" style={{ maxWidth: 760 }}>
          Attention Bot monitors channels permitted by server administrators and delivers relevant alerts to
          opted-in members based on their configured topics, keywords, channels, and custom rules. Permissions
          are verified live against Discord before any message is stored, surfaced, or explained.
        </p>

        <div className="row" style={{ paddingTop: 6 }}>
          {auth.oauthConfigured && (
            <a href="/oauth2/login" className="btn btn-primary">
              <LogIn size={16} />
              Sign in with Discord
            </a>
          )}

          {auth.botInviteUrl && (
            <a
              href={auth.botInviteUrl}
              target="_blank"
              rel="noopener noreferrer"
              className={`btn ${auth.oauthConfigured ? '' : 'btn-primary'}`}
            >
              <Server size={16} />
              Add Bot to Your Server
              <ExternalLink size={14} />
            </a>
          )}
        </div>

        {!auth.oauthConfigured && (
          <div className="banner banner-info" style={{ marginTop: 4 }}>
            <Lock size={16} style={{ flexShrink: 0, marginTop: 2 }} />
            <div style={{ fontSize: 13.5 }}>
              {auth.botInviteUrl ? (
                <>
                  <strong>Discord OAuth2 sign-in is waiting on your Client Secret.</strong> Your bot’s
                  Application ID is already connected; add <code>DISCORD_CLIENT_SECRET</code> in{' '}
                  <code>bot/.env</code> and register <code>http://localhost:8080/oauth2/callback</code> in
                  the Discord Developer Portal under <strong>OAuth2 → Redirects</strong>.
                </>
              ) : (
                <>
                  <strong>Discord OAuth2 is not configured yet.</strong> Set <code>DISCORD_CLIENT_ID</code>{' '}
                  and <code>DISCORD_CLIENT_SECRET</code> in <code>bot/.env</code> to enable Discord sign-in.
                </>
              )}
              {auth.devLoginEnabled && (
                <> You can sign in immediately below using <strong>Local Development Sign-In</strong>.</>
              )}
            </div>
          </div>
        )}
      </section>

      <div className="grid-3">
        <div className="card stack-sm">
          <div className="row">
            <Sliders size={18} color="#8ea1ff" />
            <h3>For Server Members</h3>
          </div>
          <p className="muted" style={{ fontSize: 14 }}>
            Opt in per server, pick topics, keywords, and important channels, build plain-language custom rules,
            set quiet hours and hourly limits, review your 7-day notification inbox, and delete your data anytime.
          </p>
        </div>

        <div className="card stack-sm">
          <div className="row">
            <ShieldCheck size={18} color="#86efac" />
            <h3>For Server Owners</h3>
          </div>
          <p className="muted" style={{ fontSize: 14 }}>
            Enable or pause intelligence for your server, choose all-channel or selected-channel scope, exclude
            private channels, define custom server topics, configure role summary sharing, and inspect the audit log.
          </p>
        </div>

        <div className="card stack-sm">
          <div className="row">
            <Lock size={18} color="#fde68a" />
            <h3>Privacy &amp; Access Control</h3>
          </div>
          <p className="muted" style={{ fontSize: 14 }}>
            Channel visibility is checked live in Discord. Un-enrolled members are not tracked, message previews
            are encrypted briefly and expired automatically, and feedback never modifies settings without consent.
          </p>
        </div>
      </div>

      {auth.devLoginEnabled && (
        <section className="card stack-md" style={{ maxWidth: 520 }}>
          <div className="row-between">
            <div className="row">
              <Bell size={18} color="#f59e0b" />
              <h3>Local Development Sign-In</h3>
            </div>
            <span className="badge badge-warning">Dev Only</span>
          </div>
          <p className="subtle">
            Enabled because <code>attention.web.dev-login-enabled=true</code>. Enter a numeric Discord User ID
            from a connected server to test member or Manage Server views locally.
          </p>
          <form onSubmit={submitDev} className="stack-md">
            <div className="field">
              <label htmlFor="dev-user-id">Discord User ID</label>
              <input
                id="dev-user-id"
                className="input mono"
                placeholder="e.g. 123456789012345678"
                value={devUserId}
                onChange={(e) => setDevUserId(e.target.value)}
                required
              />
            </div>
            <div className="field">
              <label htmlFor="dev-username">Display Name (optional)</label>
              <input
                id="dev-username"
                className="input"
                placeholder="Local Tester"
                value={devUsername}
                onChange={(e) => setDevUsername(e.target.value)}
              />
            </div>
            <div className="row">
              <button type="submit" className="btn btn-primary" disabled={busy}>
                {busy ? 'Signing in…' : 'Sign in locally'}
              </button>
            </div>
          </form>
        </section>
      )}
    </div>
  );
}
