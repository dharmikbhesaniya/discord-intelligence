import { CheckCircle2, RefreshCw, ThumbsDown, ThumbsUp } from 'lucide-react';
import { api } from '../../api';
import { MessagePreview, OpenInDiscord, WhyExplanation } from '../../shared/InboxItemParts';
import { formatRelativeTime } from '../../shared/Ui';
import type { MemberTabProps } from './useMemberWorkspace';

/** This server's notification inbox (last 7 days) with Why, feedback and suggested changes. */
export function InboxTab({ m, ws, guildId, onNotify }: MemberTabProps) {
  const {
    busy, inboxPage, inboxData, inboxLoading, expandedWhy, setExpandedWhy, openFeedbackId, setOpenFeedbackId,
    selectedReason, setSelectedReason, feedbackResults, setFeedbackResults, appliedFeedback,
    setAppliedFeedback, loadWorkspace, loadInbox, handleAction,
  } = m;
  return (
    <section className="card stack-md">
      <div className="row-between">
        <div>
          <h2>Notification Inbox (Last 7 Days)</h2>
          <p className="subtle">
            Deleted messages and channels you can no longer view are filtered out automatically.
          </p>
        </div>
        <button
          type="button"
          className="btn btn-sm"
          disabled={inboxLoading}
          onClick={() => void loadInbox(inboxPage)}
        >
          <RefreshCw size={14} /> Refresh
        </button>
      </div>

      {inboxLoading ? (
        <p className="muted">Loading inbox…</p>
      ) : !inboxData || inboxData.items.length === 0 ? (
        <div className="card-subtle">
          <p className="muted">No notifications found in the last 7 days for your visible channels.</p>
        </div>
      ) : (
        <div className="stack-md">
          {inboxData.items.map((item) => {
            const fb = feedbackResults[item.decisionId];
            const applied = appliedFeedback[item.decisionId];
            const isWhyOpen = Boolean(expandedWhy[item.decisionId]);
            const isFeedbackOpen = openFeedbackId === item.decisionId;

            return (
              <div key={item.decisionId} className="card-subtle stack-sm">
                <div className="row-between">
                  <div className="row">
                    <span className="badge badge-accent">{item.eventType}</span>
                    <span className="badge">{item.outcome}</span>
                    <span className="subtle">#{item.channelName}</span>
                    <span className="subtle">Score {item.score}</span>
                  </div>
                  <span className="subtle">{formatRelativeTime(item.createdAt)}</span>
                </div>

                <MessagePreview text={item.text} />

                <div className="row-between" style={{ paddingTop: 4 }}>
                  <div className="row">
                    <OpenInDiscord href={item.jumpUrl} />
                    <button
                      type="button"
                      className="btn btn-sm"
                      onClick={() =>
                        setExpandedWhy((p) => ({ ...p, [item.decisionId]: !isWhyOpen }))
                      }
                    >
                      {isWhyOpen ? 'Hide Why' : 'Why am I seeing this?'}
                    </button>
                  </div>

                  <div className="row">
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={busy}
                      onClick={() =>
                        handleAction(async () => {
                          await api.submitFeedback(guildId, item.decisionId, true, null);
                          setOpenFeedbackId(null);
                          onNotify('success', 'Marked as useful.');
                        })
                      }
                    >
                      <ThumbsUp size={13} /> Useful
                    </button>
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={busy}
                      onClick={() =>
                        setOpenFeedbackId(isFeedbackOpen ? null : item.decisionId)
                      }
                    >
                      <ThumbsDown size={13} /> Not useful
                    </button>
                  </div>
                </div>

                {isWhyOpen && <WhyExplanation text={item.explanation} />}

                {isFeedbackOpen && (
                  <div className="card stack-sm" style={{ padding: 14 }}>
                    <strong style={{ fontSize: 13.5 }}>What was off about this alert?</strong>
                    <div className="row">
                      <select
                        aria-label="Feedback reason"
                        className="select"
                        style={{ maxWidth: 280 }}
                        value={selectedReason}
                        onChange={(e) => setSelectedReason(e.target.value)}
                      >
                        {ws.feedbackReasonOptions.map((r) => (
                          <option key={r.id} value={r.id}>
                            {r.label}
                          </option>
                        ))}
                      </select>
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={busy}
                        onClick={() =>
                          handleAction(async () => {
                            const res = await api.submitFeedback(
                              guildId,
                              item.decisionId,
                              false,
                              selectedReason
                            );
                            setFeedbackResults((p) => ({ ...p, [item.decisionId]: res }));
                            setOpenFeedbackId(null);
                            onNotify('info', 'Feedback recorded.');
                          })
                        }
                      >
                        Submit Feedback
                      </button>
                    </div>
                  </div>
                )}

                {fb?.suggestionDescription && fb.reason && !applied && (
                  <div className="banner banner-warning row-between">
                    <div>
                      <strong>Suggested adjustment:</strong> {fb.suggestionDescription}
                    </div>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={busy}
                      onClick={() =>
                        handleAction(async () => {
                          const res = await api.applyFeedback(guildId, item.decisionId, fb.reason!);
                          setAppliedFeedback((p) => ({ ...p, [item.decisionId]: res.message }));
                          onNotify('success', `Applied: ${res.message}`);
                          await loadWorkspace();
                        })
                      }
                    >
                      Apply Change
                    </button>
                  </div>
                )}

                {applied && (
                  <div className="banner banner-success row-between">
                    <div>
                      <CheckCircle2 size={16} /> Applied setting change: {applied}
                    </div>
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={busy}
                      onClick={() =>
                        handleAction(async () => {
                          const res = await api.undoFeedback(guildId, item.decisionId);
                          setAppliedFeedback((p) => {
                            const next = { ...p };
                            delete next[item.decisionId];
                            return next;
                          });
                          onNotify('info', res.message);
                          await loadWorkspace();
                        })
                      }
                    >
                      Undo
                    </button>
                  </div>
                )}
              </div>
            );
          })}

          <div className="row-between">
            <button
              type="button"
              className="btn btn-sm"
              disabled={inboxPage === 0 || inboxLoading}
              onClick={() => void loadInbox(Math.max(0, inboxPage - 1))}
            >
              Previous
            </button>
            <span className="subtle">Page {inboxPage + 1}</span>
            <button
              type="button"
              className="btn btn-sm"
              disabled={!inboxData.hasMore || inboxLoading}
              onClick={() => void loadInbox(inboxPage + 1)}
            >
              Next
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
