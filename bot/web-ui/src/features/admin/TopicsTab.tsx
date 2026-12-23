import { Plus, Trash2 } from 'lucide-react';
import { api } from '../../api';
import type { AdminTabProps } from './useAdminWorkspace';

/** Server-specific topic vocabulary. */
export function TopicsTab({ a, ws, guildId, onNotify }: AdminTabProps) {
  const {
    setWs, busy, topicName, setTopicName, topicWords, setTopicWords, slugPreview, runAction,
  } = a;
  return (
    <div className="stack-lg">
      <section className="card stack-md">
        <div>
          <h2>Add or Update a Server Topic</h2>
          <p className="subtle">
            Define server-specific vocabulary (up to 25 topics, 20 terms each). Built-in topics cannot be
            overwritten: {ws.builtInTopics.join(', ')}.
          </p>
        </div>

        <div className="grid-2">
          <div className="field">
            <label htmlFor="srv-topic-name">Topic ID (2–32 chars, letters/digits/dashes)</label>
            <input
              id="srv-topic-name"
              className="input"
              placeholder="e.g. qa or payments"
              value={topicName}
              onChange={(e) => setTopicName(e.target.value)}
            />
            {slugPreview && <span className="subtle">Normalized ID: <code>{slugPreview}</code></span>}
          </div>

          <div className="field">
            <label htmlFor="srv-topic-words">Match Terms (comma-separated)</label>
            <input
              id="srv-topic-words"
              className="input"
              placeholder="e.g. staging, test env, regression"
              value={topicWords}
              onChange={(e) => setTopicWords(e.target.value)}
            />
          </div>
        </div>

        <div>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy || !slugPreview}
            onClick={() =>
              runAction(async () => {
                const updated = await api.upsertServerTopic(guildId, slugPreview, topicWords);
                setWs((prev) => (prev ? { ...prev, serverTopics: updated } : prev));
                setTopicName('');
                setTopicWords('');
                onNotify('success', `Saved server topic “${slugPreview}”.`);
              })
            }
          >
            <Plus size={15} /> Save Server Topic
          </button>
        </div>
      </section>

      <section className="card stack-md">
        <h2>Configured Server Topics ({ws.serverTopics.length} / 25)</h2>
        {ws.serverTopics.length === 0 ? (
          <p className="subtle">No custom server topics yet.</p>
        ) : (
          <div className="stack-sm">
            {ws.serverTopics.map((t) => (
              <div key={t.id} className="card-subtle row-between">
                <div className="stack-sm" style={{ gap: 2 }}>
                  <strong>{t.id}</strong>
                  <span className="subtle">Terms: {t.terms.join(', ')}</span>
                </div>
                <div className="row">
                  <button
                    type="button"
                    className="btn btn-sm"
                    onClick={() => {
                      setTopicName(t.id);
                      setTopicWords(t.terms.join(', '));
                    }}
                  >
                    Edit
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    disabled={busy}
                    onClick={() =>
                      runAction(async () => {
                        const updated = await api.removeServerTopic(guildId, t.id);
                        setWs((prev) => (prev ? { ...prev, serverTopics: updated } : prev));
                        onNotify('info', `Removed topic “${t.id}”.`);
                      })
                    }
                  >
                    <Trash2 size={14} /> Remove
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
