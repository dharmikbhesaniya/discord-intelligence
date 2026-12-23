import { AlertTriangle, ArrowLeft, Bell, BellOff, Clock, Hash, Inbox, Shield, Tag, Wand2 } from 'lucide-react';
import { api } from '../../api';
import { TabButton } from '../../shared/TabButton';
import { ConfirmModal, ServerAvatar } from '../../shared/Ui';
import { ChannelsTab } from './ChannelsTab';
import { DeliveryTab } from './DeliveryTab';
import { InboxTab } from './InboxTab';
import { OptInPanel } from './OptInPanel';
import { OverviewTab } from './OverviewTab';
import { RulesTab } from './RulesTab';
import { TopicsTab } from './TopicsTab';
import { useMemberWorkspace } from './useMemberWorkspace';

export function MemberWorkspace({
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
  const m = useMemberWorkspace(guildId, onNotify);
  const { ws, loading, loadError, tab, setTab, forgetOpen, setForgetOpen, busy, loadWorkspace, handleAction } = m;

  if (loading) {
    return <div className="card">Loading personal settings…</div>;
  }

  if (loadError || !ws) {
    return (
      <div className="card stack-md">
        <div className="banner banner-danger">
          <AlertTriangle size={18} />
          <span>{loadError ?? 'Workspace unavailable.'}</span>
        </div>
        <div>
          <button type="button" className="btn" onClick={() => onNavigate('/')}>
            <ArrowLeft size={15} /> Back to Servers
          </button>
        </div>
      </div>
    );
  }

  const tabProps = { m, ws, guildId, onNotify, onServersChanged };
  const needsConsent = !ws.enrollment || ws.enrollment.consentVersion < ws.requiredConsentVersion;

  return (
    <div className="stack-lg">
      {/* Header */}
      <div className="card stack-md">
        <div className="row-between">
          <div className="row">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => onNavigate('/')}>
              <ArrowLeft size={15} /> Servers
            </button>
            <ServerAvatar name={ws.guildName} iconUrl={ws.guildIconUrl} />
            <div className="stack-sm" style={{ gap: 2 }}>
              <div className="row">
                <h1 style={{ fontSize: 22 }}>{ws.guildName}</h1>
                <span className="badge badge-accent">Personal Alert Settings</span>
              </div>
              <span className="subtle">
                {ws.visibleChannels.length} visible channels · Privacy-checked live against Discord
              </span>
            </div>
          </div>

          <div className="row">
            {ws.canManageServer && (
              <button
                type="button"
                className="btn"
                onClick={() => onNavigate(`/servers/${guildId}/admin`)}
              >
                <Shield size={15} /> Server Owner Settings
              </button>
            )}
          </div>
        </div>

        {!ws.intelligenceEnabled && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Attention Intelligence is currently paused by this server’s administrators.</strong> You can
              update your preferences here, and alerts will resume once an admin turns intelligence on.
            </div>
          </div>
        )}

        {ws.intelligenceEnabled && !ws.allowDm && (
          <div className="banner banner-info">
            <BellOff size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Direct Messages are disabled by server policy.</strong> Matches are recorded in your private
              inbox below, and DMs will not be sent.
            </div>
          </div>
        )}

        {ws.enrollment && !ws.enrollment.dmAvailable && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Discord could not deliver a DM to your account.</strong> Enable “Allow direct messages from
              server members” for this server in Discord, then click below (or run <code>/attention resume</code>).
              <div style={{ marginTop: 8 }}>
                <button
                  type="button"
                  className="btn"
                  disabled={busy}
                  onClick={() =>
                    handleAction(async () => {
                      await api.resume(guildId);
                      onNotify('success', 'DMs will be tried again.');
                      await loadWorkspace();
                    })
                  }
                >
                  I turned DMs back on
                </button>
              </div>
            </div>
          </div>
        )}

        {ws.limitedMode && (
          <div className="banner banner-warning">
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Limited mode active:</strong> This bot instance runs without the Message Content intent and
              only evaluates messages that mention the bot or are shared via <em>Apps → Track this</em>.
            </div>
          </div>
        )}
      </div>

      {/* Onboarding / Consent Gate */}
      {needsConsent ? (
        <OptInPanel {...tabProps} />
      ) : (
        <>
          {/* Enrolled Tabs */}
          <div className="tabs" role="tablist">
            <TabButton active={tab === 'overview'} onClick={() => setTab('overview')} icon={<Bell size={15} />}>
              Overview
            </TabButton>
            <TabButton active={tab === 'topics'} onClick={() => setTab('topics')} icon={<Tag size={15} />}>
              Topics &amp; Keywords
            </TabButton>
            <TabButton active={tab === 'channels'} onClick={() => setTab('channels')} icon={<Hash size={15} />}>
              Channels &amp; Kinds
            </TabButton>
            <TabButton active={tab === 'rules'} onClick={() => setTab('rules')} icon={<Wand2 size={15} />}>
              Custom Rules ({ws.profile.rules.length})
            </TabButton>
            <TabButton active={tab === 'delivery'} onClick={() => setTab('delivery')} icon={<Clock size={15} />}>
              Delivery &amp; Quiet Hours
            </TabButton>
            <TabButton active={tab === 'inbox'} onClick={() => setTab('inbox')} icon={<Inbox size={15} />}>
              Inbox
            </TabButton>
          </div>

          {tab === 'overview' && <OverviewTab {...tabProps} />}
          {tab === 'topics' && <TopicsTab {...tabProps} />}
          {tab === 'channels' && <ChannelsTab {...tabProps} />}
          {tab === 'rules' && <RulesTab {...tabProps} />}
          {tab === 'delivery' && <DeliveryTab {...tabProps} />}
          {tab === 'inbox' && <InboxTab {...tabProps} />}
        </>
      )}

      <ConfirmModal
        open={forgetOpen}
        title={`Delete all personal data in ${ws.guildName}?`}
        body="This permanently removes your opt-in enrollment, watched/muted topics, keywords, channel overrides, custom rules, notification decisions, and feedback for this server."
        confirmLabel="Yes, Delete My Data"
        danger
        busy={busy}
        onCancel={() => setForgetOpen(false)}
        onConfirm={() =>
          handleAction(async () => {
            await api.forgetMember(guildId);
            setForgetOpen(false);
            onNotify('info', 'All your personal data in this server has been deleted.');
            await loadWorkspace();
            onServersChanged();
          })
        }
      />
    </div>
  );
}
