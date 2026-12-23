import { Check, CheckCircle2, Lock } from 'lucide-react';
import { api } from '../../api';
import { toggle } from '../../shared/lists';
import { ModeChoices } from './ModeChoices';
import type { MemberTabProps } from './useMemberWorkspace';

/** The privacy notice and opt-in form, shown until the member has accepted the current notice. */
export function OptInPanel({ m, ws, guildId, onNotify, onServersChanged }: MemberTabProps) {
  const {
    busy, obTopics, setObTopics, obEvents, setObEvents, obMode, setObMode, loadWorkspace, allTopics,
    handleAction,
  } = m;
  return (
    <section className="card stack-md">
      <div className="row-between">
        <div>
          <h2>
            {ws.enrollment ? 'Updated Privacy Notice — Re-confirm Opt-In' : 'Opt In to Personal Alerts'}
          </h2>
          <p className="subtle">
            Review how message processing works in {ws.guildName}, choose your starting topics, and opt in.
          </p>
        </div>
        <span className="badge">Consent v{ws.requiredConsentVersion}</span>
      </div>

      <div className="card-subtle stack-sm" style={{ whiteSpace: 'pre-line', fontSize: 14 }}>
        <div className="row">
          <Lock size={16} color="#8ea1ff" />
          <strong>Privacy &amp; Data Notice</strong>
        </div>
        <p className="muted">{ws.consentNotice}</p>
      </div>

      <div className="stack-sm" role="group" aria-label="Start from a template">
        <strong>Start from a template (optional)</strong>
        <span className="subtle">
          It only fills in the choices below. Check and change them, then opt in; nothing is saved before that.
        </span>
        <div className="row">
          {ws.setupTemplates.map((t) => (
            <button
              key={t.id}
              type="button"
              className="btn btn-sm"
              title={t.description}
              onClick={() => {
                const known = new Set(allTopics.map((x) => x.id));
                setObTopics(t.topics.filter((x) => known.has(x)));
                setObEvents(t.eventTypes);
                setObMode(t.deliveryMode);
                onNotify('info', `Filled in the ${t.name} template. Review the choices below, then opt in.`);
              }}
            >
              {t.name}
              <span id={`tpl-${t.id}`} className="sr-only">: {t.description}</span>
            </button>
          ))}
        </div>
      </div>

      <div className="stack-sm">
        <strong>1. Pick at least one topic to watch</strong>
        <div className="chip-grid">
          {allTopics.map((t) => {
            const active = obTopics.includes(t.id);
            return (
              <button
                key={t.id}
                type="button"
                className={`chip ${active ? 'chip-watch' : ''}`}
                aria-pressed={active}
                onClick={() =>
                  setObTopics((prev) => toggle(prev, t.id))
                }
              >
                {active && <Check size={13} />}
                <span>{t.id}</span>
                {t.server && <span className="subtle">(server)</span>}
              </button>
            );
          })}
        </div>
      </div>

      <div className="stack-sm">
        <strong>2. Kinds of messages you care about</strong>
        <div className="chip-grid">
          {ws.eventTypeOptions.map((opt) => {
            const active = obEvents.includes(opt.id);
            return (
              <button
                key={opt.id}
                type="button"
                className={`chip ${active ? 'chip-watch' : ''}`}
                aria-pressed={active}
                onClick={() =>
                  setObEvents((prev) => toggle(prev, opt.id))
                }
              >
                {active && <Check size={13} />}
                <span>{opt.label}</span>
              </button>
            );
          })}
        </div>
      </div>

      <div className="stack-sm">
        <strong>3. Delivery preference</strong>
        <ModeChoices options={ws.deliveryModeOptions} value={obMode} onChange={setObMode} />
      </div>

      <div className="row" style={{ paddingTop: 6 }}>
        <button
          type="button"
          className="btn btn-primary"
          disabled={busy || !ws.intelligenceEnabled || obTopics.length === 0}
          onClick={() =>
            handleAction(async () => {
              await api.optIn(guildId, obTopics, obEvents, obMode);
              onNotify('success', 'You are opted in. Your personal alert workspace is ready.');
              await loadWorkspace();
              onServersChanged();
            })
          }
        >
          <CheckCircle2 size={16} />
          {busy ? 'Saving…' : 'Accept Notice & Opt In'}
        </button>
        {!ws.intelligenceEnabled && (
          <span className="subtle">Opt-in requires a server admin to enable Attention Intelligence first.</span>
        )}
      </div>
    </section>
  );
}
