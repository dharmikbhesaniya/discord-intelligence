import { Plus, Sparkles, Trash2 } from 'lucide-react';
import { api } from '../../api';
import { toggle } from '../../shared/lists';
import type { MemberTabProps } from './useMemberWorkspace';

/** Custom rules: draft one from plain words, build it, and manage existing rules. */
export function RulesTab({ m, ws, guildId, onNotify }: MemberTabProps) {
  const {
    busy, proposalText, setProposalText, ruleName, setRuleName, rulePhrases, setRulePhrases,
    ruleAllPhrases, setRuleAllPhrases, ruleTopics, setRuleTopics, ruleEvents, setRuleEvents, ruleChannels,
    setRuleChannels, ruleAction, setRuleAction, loadWorkspace, allTopics, formatRuleDescription, handleAction,
  } = m;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div className="row">
          <Sparkles size={18} color="#8ea1ff" />
          <h2>Describe a Rule in Plain Words</h2>
        </div>
        <p className="subtle">
          Enter what you want to be alerted about (for example:{' '}
          <code>alert me when someone says "deploy failed" in #qa</code>) to pre-fill the rule builder
          below for review.
        </p>
        <div className="row">
          <input
            type="text"
            aria-label="Plain-language rule description"
            className="input"
            style={{ flex: 1, minWidth: 240 }}
            placeholder='e.g. alert me when someone mentions "billing outage" or "payment error"'
            value={proposalText}
            onChange={(e) => setProposalText(e.target.value)}
          />
          <button
            type="button"
            className="btn"
            disabled={busy || proposalText.trim().length < 5}
            onClick={() =>
              handleAction(async () => {
                const draft = await api.proposeRule(guildId, proposalText);
                setRuleName(draft.name);
                setRulePhrases(draft.phrases.join(', '));
                setRuleAllPhrases(draft.allPhrases);
                setRuleTopics(draft.topics);
                setRuleEvents(draft.eventTypes);
                setRuleChannels(draft.channelIds);
                setRuleAction(draft.action);
                onNotify(
                  draft.warnings?.length ? 'warning' : 'info',
                  (draft.aiDrafted
                    ? 'Drafted with AI help and filled in below. Check it, then click Save Rule.'
                    : 'Draft rule populated below. Review and click Save Rule.') +
                    (draft.warnings?.length ? ' ' + draft.warnings.join(' ') : ''),
                );
              })
            }
          >
            <Sparkles size={15} /> Draft Rule
          </button>
        </div>
      </section>

      <section className="card stack-md">
        <h2>Create Custom Rule</h2>
        <div className="grid-2">
          <div className="field">
            <label htmlFor="rule-name">Rule Name (1–60 characters)</label>
            <input
              id="rule-name"
              className="input"
              maxLength={60}
              placeholder="e.g. QA deploy failures"
              value={ruleName}
              onChange={(e) => setRuleName(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="rule-action">Action when matched</label>
            <select
              id="rule-action"
              className="select"
              value={ruleAction}
              onChange={(e) => setRuleAction(e.target.value as 'NOTIFY' | 'IMPORTANT' | 'DIGEST' | 'NEVER')}
            >
              <option value="NOTIFY">Notify me right away</option>
              <option value="IMPORTANT">Treat as important (score normally)</option>
              <option value="DIGEST">Only in my digest (never a DM by itself; critical alerts still interrupt)</option>
              <option value="NEVER">Never notify me</option>
            </select>
          </div>
        </div>

        <div className="grid-2">
          <div className="field">
            <label htmlFor="rule-phrases">Phrases (comma-separated, max 10)</label>
            <input
              id="rule-phrases"
              className="input"
              placeholder="e.g. deploy failed, build failed"
              value={rulePhrases}
              onChange={(e) => setRulePhrases(e.target.value)}
            />
          </div>
          <div className="field">
            <label>Phrase Match Mode</label>
            <div className="segmented" style={{ alignSelf: 'flex-start' }}>
              <button
                type="button"
                className={!ruleAllPhrases ? 'active' : ''}
                onClick={() => setRuleAllPhrases(false)}
              >
                Match ANY phrase
              </button>
              <button
                type="button"
                className={ruleAllPhrases ? 'active' : ''}
                onClick={() => setRuleAllPhrases(true)}
              >
                Match ALL phrases
              </button>
            </div>
          </div>
        </div>

        <div className="stack-sm">
          <span className="subtle">Optional Topic filter (leave empty for any)</span>
          <div className="chip-grid">
            {allTopics.map((t) => {
              const active = ruleTopics.includes(t.id);
              return (
                <button
                  key={t.id}
                  type="button"
                  className={`chip ${active ? 'chip-watch' : ''}`}
                  aria-pressed={active}
                  onClick={() =>
                    setRuleTopics((p) => toggle(p, t.id))
                  }
                >
                  {t.id}
                </button>
              );
            })}
          </div>
        </div>

        <div className="stack-sm">
          <span className="subtle">Optional Message Kind filter (leave empty for any)</span>
          <div className="chip-grid">
            {ws.eventTypeOptions.map((ev) => {
              const active = ruleEvents.includes(ev.id);
              return (
                <button
                  key={ev.id}
                  type="button"
                  className={`chip ${active ? 'chip-watch' : ''}`}
                  aria-pressed={active}
                  onClick={() =>
                    setRuleEvents((p) => toggle(p, ev.id))
                  }
                >
                  {ev.label}
                </button>
              );
            })}
          </div>
        </div>

        <div className="stack-sm">
          <span className="subtle">Optional Visible Channel filter (leave empty for anywhere)</span>
          <div className="chip-grid">
            {ws.visibleChannels.map((ch) => {
              const active = ruleChannels.includes(ch.id);
              return (
                <button
                  key={ch.id}
                  type="button"
                  className={`chip ${active ? 'chip-high' : ''}`}
                  aria-pressed={active}
                  onClick={() =>
                    setRuleChannels((p) => toggle(p, ch.id))
                  }
                >
                  #{ch.name}
                </button>
              );
            })}
          </div>
        </div>

        <div className="row">
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy || ws.profile.rules.length >= 20}
            onClick={() =>
              handleAction(async () => {
                const phrases = rulePhrases
                  .split(',')
                  .map((s) => s.trim())
                  .filter(Boolean);
                const saved = await api.addRule(guildId, {
                  name: ruleName,
                  phrases,
                  allPhrases: ruleAllPhrases,
                  topics: ruleTopics,
                  eventTypes: ruleEvents,
                  channelIds: ruleChannels,
                  action: ruleAction,
                });
                setRuleName('');
                setRulePhrases('');
                setRuleAllPhrases(false);
                setRuleTopics([]);
                setRuleEvents([]);
                setRuleChannels([]);
                onNotify(
                  saved.warnings?.length ? 'warning' : 'success',
                  'Custom rule saved.' + (saved.warnings?.length ? ' ' + saved.warnings.join(' ') : ''),
                );
                await loadWorkspace();
              })
            }
          >
            <Plus size={15} /> Save Rule
          </button>
        </div>
      </section>

      <section className="card stack-md">
        <h2>Your Custom Rules ({ws.profile.rules.length} / 20)</h2>
        {ws.profile.rules.length === 0 ? (
          <p className="subtle">No custom rules yet. Create one above to combine words, topics, kinds, or channels.</p>
        ) : (
          <div className="stack-sm">
            {ws.profile.rules.map((rule) => (
              <div key={rule.id ?? rule.name} className="card-subtle row-between">
                <div className="stack-sm" style={{ gap: 3 }}>
                  <div className="row">
                    <strong>{rule.name}</strong>
                    <span
                      className={`badge ${
                        rule.action === 'NOTIFY'
                          ? 'badge-success'
                          : rule.action === 'NEVER'
                          ? 'badge-danger'
                          : 'badge-accent'
                      }`}
                    >
                      {rule.action === 'DIGEST' ? 'DIGEST ONLY' : rule.action}
                    </span>
                    {rule.id && ws.snoozedUntil[rule.id] && (
                      <span className="badge">
                        Snoozed {ws.snoozedUntil[rule.id].startsWith('9999') ? 'until you resume it'
                          : `until ${new Date(ws.snoozedUntil[rule.id]).toLocaleString()}`}
                      </span>
                    )}
                  </div>
                  <span className="muted" style={{ fontSize: 13.5 }}>
                    {formatRuleDescription(rule)}
                  </span>
                </div>
                {rule.id && (
                  <div className="row">
                  {ws.snoozedUntil[rule.id] ? (
                    <button type="button" className="btn btn-sm" disabled={busy}
                      onClick={() => handleAction(async () => {
                        await api.snoozeRule(guildId, rule.id!, 'resume');
                        onNotify('success', `“${rule.name}” matches again.`);
                        await loadWorkspace();
                      })}>
                      Resume
                    </button>
                  ) : (
                    <select className="select" aria-label={`Snooze ${rule.name}`} disabled={busy} value=""
                      onChange={(e) => {
                        const d = e.target.value as '1h' | '1d' | '1w' | 'forever';
                        if (!d) return;
                        void handleAction(async () => {
                          await api.snoozeRule(guildId, rule.id!, d);
                          onNotify('success', `“${rule.name}” is snoozed.`);
                          await loadWorkspace();
                        });
                      }}>
                      <option value="">Snooze…</option>
                      <option value="1h">for 1 hour</option>
                      <option value="1d">for 1 day</option>
                      <option value="1w">for 1 week</option>
                      <option value="forever">until I resume it</option>
                    </select>
                  )}
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    disabled={busy}
                    onClick={() =>
                      handleAction(async () => {
                        await api.removeRule(guildId, rule.id!);
                        onNotify('info', `Removed rule “${rule.name}”.`);
                        await loadWorkspace();
                      })
                    }
                  >
                    <Trash2 size={14} /> Delete
                  </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
