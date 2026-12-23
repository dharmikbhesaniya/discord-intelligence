import { api } from '../../api';
import type { MemberTabProps } from './useMemberWorkspace';

/** Watched and muted topics, temporary interests and keywords. */
export function TopicsTab({ m, ws, guildId, onNotify }: MemberTabProps) {
  const {
    busy, seen, watchTopics, setWatchTopics, muteTopics, setMuteTopics, watchKeywordsText,
    setWatchKeywordsText, alwaysKeywordsText, setAlwaysKeywordsText, tempType, setTempType, tempValue,
    setTempValue, tempDays, setTempDays, loadWorkspace, allTopics, handleAction,
  } = m;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 3 }}>
            <h2>Topics</h2>
            <p className="subtle">
              Choose topics to watch or mute (max 25 each). If a topic is in both states, Mute wins.
            </p>
          </div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={() =>
              handleAction(async () => {
                const res = await api.saveTopics(guildId, watchTopics, muteTopics, seen.current.profile ?? undefined);
                setWatchTopics(res.watchedTopics);
                setMuteTopics(res.mutedTopics);
                if (seen.current.profile) {
                  seen.current.profile = { ...seen.current.profile, topics: res.watchedTopics, mutedTopics: res.mutedTopics };
                }
                if (res.warning) {
                  onNotify('warning', res.warning);
                } else {
                  onNotify('success', 'Topic preferences saved.');
                }
              })
            }
          >
            Save Topics
          </button>
        </div>

        <div className="card-subtle stack-sm" aria-label="Temporary interests">
          <strong>Follow something for a few days</strong>
          <span className="subtle">It stops by itself, e.g. a keyword during an incident week. Your saved topics and keywords don't change.</span>
          <div className="row">
            <select className="select" aria-label="Topic or keyword" value={tempType}
              onChange={(e) => setTempType(e.target.value as 'TOPIC' | 'KEYWORD')}>
              <option value="KEYWORD">Keyword</option>
              <option value="TOPIC">Topic</option>
            </select>
            {tempType === 'TOPIC' ? (
              <select className="select" aria-label="Topic" value={tempValue} onChange={(e) => setTempValue(e.target.value)}>
                <option value="">Choose a topic…</option>
                {allTopics.map((t) => (
                  <option key={t.id} value={t.id}>{t.id}</option>
                ))}
              </select>
            ) : (
              <input className="input" aria-label="Keyword" placeholder="e.g. kraken" value={tempValue}
                onChange={(e) => setTempValue(e.target.value)} />
            )}
            <select className="select" aria-label="For how long" value={tempDays} onChange={(e) => setTempDays(Number(e.target.value))}>
              <option value={1}>for 1 day</option>
              <option value={3}>for 3 days</option>
              <option value={7}>for 7 days</option>
              <option value={14}>for 14 days</option>
              <option value={30}>for 30 days</option>
            </select>
            <button type="button" className="btn btn-sm" disabled={busy || !tempValue.trim()}
              onClick={() => handleAction(async () => {
                await api.addTemporary(guildId, tempType, tempValue.trim(), tempDays);
                setTempValue('');
                onNotify('success', 'Following it for now.');
                await loadWorkspace();
              })}>
              Follow
            </button>
          </div>
          {ws.temporary.map((t) => (
            <div key={t.id} className="row">
              <span className="badge">{t.type === 'TOPIC' ? 'topic' : 'keyword'}</span>
              <strong>{t.value}</strong>
              <span className="subtle">until {new Date(t.until).toLocaleString()}</span>
              <button type="button" className="btn btn-sm" disabled={busy} aria-label={`Stop following ${t.value}`}
                onClick={() => handleAction(async () => {
                  await api.removeTemporary(guildId, t.id);
                  await loadWorkspace();
                })}>
                Stop
              </button>
            </div>
          ))}
        </div>

        <div className="stack-sm">
          {allTopics.map((t) => {
            const isWatch = watchTopics.includes(t.id);
            const isMute = muteTopics.includes(t.id);
            return (
              <div key={t.id} className="card-subtle row-between">
                <div className="stack-sm" style={{ gap: 2 }}>
                  <div className="row">
                    <strong>{t.id}</strong>
                    {t.server && <span className="badge badge-accent">Server Topic</span>}
                  </div>
                  {t.terms.length > 0 && (
                    <span className="subtle">Terms: {t.terms.join(', ')}</span>
                  )}
                </div>
                <div className="segmented" role="group" aria-label={`Topic ${t.id}`}>
                  <button
                    type="button"
                    aria-pressed={!isWatch && !isMute}
                    className={!isWatch && !isMute ? 'active' : ''}
                    onClick={() => {
                      setWatchTopics((p) => p.filter((x) => x !== t.id));
                      setMuteTopics((p) => p.filter((x) => x !== t.id));
                    }}
                  >
                    Neutral
                  </button>
                  <button
                    type="button"
                    aria-pressed={isWatch}
                    className={isWatch ? 'active-good' : ''}
                    onClick={() => {
                      setMuteTopics((p) => p.filter((x) => x !== t.id));
                      setWatchTopics((p) => (p.includes(t.id) ? p : [...p, t.id]));
                    }}
                  >
                    Watch
                  </button>
                  <button
                    type="button"
                    aria-pressed={isMute}
                    className={isMute ? 'active-warn' : ''}
                    onClick={() => {
                      setWatchTopics((p) => p.filter((x) => x !== t.id));
                      setMuteTopics((p) => (p.includes(t.id) ? p : [...p, t.id]));
                    }}
                  >
                    Mute
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      <section className="card stack-md">
        <div className="row-between">
          <div className="stack-sm" style={{ gap: 3 }}>
            <h2>Keywords</h2>
            <p className="subtle">
              Comma or newline separated phrases (2–64 characters each, max 100 per list).
            </p>
          </div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={() =>
              handleAction(async () => {
                const updated = await api.saveKeywords(guildId, watchKeywordsText, alwaysKeywordsText, seen.current.profile ?? undefined);
                seen.current.profile = updated;
                setWatchKeywordsText(updated.keywords.join(', '));
                setAlwaysKeywordsText(updated.alwaysKeywords.join(', '));
                onNotify('success', 'Keywords saved.');
              })
            }
          >
            Save Keywords
          </button>
        </div>

        <div className="grid-2">
          <div className="field">
            <label htmlFor="kw-watch">Watch Keywords (boost relevance)</label>
            <textarea
              id="kw-watch"
              className="textarea"
              placeholder="e.g. redis, migration, checkout api"
              value={watchKeywordsText}
              onChange={(e) => setWatchKeywordsText(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="kw-always">Always-Notify Keywords (send immediately)</label>
            <textarea
              id="kw-always"
              className="textarea"
              placeholder="e.g. sev1, prod down, rollback"
              value={alwaysKeywordsText}
              onChange={(e) => setAlwaysKeywordsText(e.target.value)}
            />
          </div>
        </div>
      </section>
    </div>
  );
}
