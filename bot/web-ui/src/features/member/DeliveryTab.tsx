import { api } from '../../api';
import { SwitchRow } from '../../shared/Ui';
import { ModeChoices } from './ModeChoices';
import type { MemberTabProps } from './useMemberWorkspace';

const COMMON_TIMEZONES = [
  'UTC',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'Europe/London',
  'Europe/Berlin',
  'Europe/Paris',
  'Asia/Kolkata',
  'Asia/Singapore',
  'Asia/Tokyo',
  'Australia/Sydney',
];

/** Delivery mode, digest time, time zone, hourly cap, quiet hours and the two opt-in switches. */
export function DeliveryTab({ m, ws, guildId, onNotify }: MemberTabProps) {
  const {
    busy, seen, deliveryMode, setDeliveryMode, digestTime, setDigestTime, quietEnabled, setQuietEnabled,
    quietStart, setQuietStart, quietEnd, setQuietEnd, timezone, setTimezone, hourlyCap, setHourlyCap,
    alsoDmOnMention, setAlsoDmOnMention, ageRestrictedOptIn, setAgeRestrictedOptIn, loadWorkspace,
    handleAction,
  } = m;
  return (
    <section className="card stack-md">
      <div className="row-between">
        <div>
          <h2>Delivery &amp; Schedule</h2>
          <p className="subtle">Control how and when Attention Bot sends notifications to you.</p>
        </div>
        <button
          type="button"
          className="btn btn-primary"
          disabled={busy}
          onClick={() =>
            handleAction(async () => {
              const quietHours = quietEnabled ? `${quietStart}-${quietEnd}` : '';
              await api.saveNotifications(guildId, {
                deliveryMode,
                digestTime,
                quietHours,
                timezone,
                hourlyCap,
                skipNativePings: !alsoDmOnMention,
                ageRestrictedOptIn,
              }, seen.current.enrollment);
              onNotify('success', 'Notification schedule saved.');
              await loadWorkspace();
            })
          }
        >
          Save Schedule
        </button>
      </div>

      <SwitchRow
        label="Also DM me when I'm @mentioned"
        description="Off (default): Discord's own mention ping is enough, so the bot doesn't DM you again. On: the bot DMs you too, under your usual settings. Saved with Save Schedule."
        checked={alsoDmOnMention}
        onChange={setAlsoDmOnMention}
      />
      <SwitchRow
        label="Include age-restricted (NSFW) channels"
        description="Off (default): you're never alerted about age-restricted channels, even ones you can open. On: you are, if this server's admins allow them. Saved with Save Schedule."
        checked={ageRestrictedOptIn}
        onChange={setAgeRestrictedOptIn}
      />

      <ModeChoices options={ws.deliveryModeOptions} value={deliveryMode} onChange={setDeliveryMode} />

      <div className="grid-3">
        <div className="field">
          <label htmlFor="digest-time">Daily Digest Time (24h)</label>
          <input
            id="digest-time"
            type="time"
            className="input"
            value={digestTime}
            onChange={(e) => setDigestTime(e.target.value)}
          />
        </div>

        <div className="field">
          <label htmlFor="tz-input">
            Time Zone{' '}
            <button
              type="button"
              className="btn-ghost btn-sm"
              style={{ padding: '0 6px', fontSize: 12 }}
              onClick={() => {
                const localTz = Intl.DateTimeFormat().resolvedOptions().timeZone;
                if (localTz) setTimezone(localTz);
              }}
            >
              Use browser ({Intl.DateTimeFormat().resolvedOptions().timeZone})
            </button>
          </label>
          <input
            id="tz-input"
            list="tz-suggestions"
            className="input"
            value={timezone}
            onChange={(e) => setTimezone(e.target.value)}
          />
          <datalist id="tz-suggestions">
            {COMMON_TIMEZONES.map((z) => (
              <option key={z} value={z} />
            ))}
          </datalist>
        </div>

        <div className="field">
          <label htmlFor="hourly-cap">Max Immediate Alerts / Hour (1–30)</label>
          <input
            id="hourly-cap"
            type="number"
            min={1}
            max={30}
            className="input"
            value={hourlyCap}
            onChange={(e) => setHourlyCap(e.target.value)}
          />
        </div>
      </div>

      <div className="card-subtle stack-md">
        <div className="row-between">
          <div>
            <strong>Quiet Hours</strong>
            <p className="subtle">Suppress immediate DMs during these local hours (digests still arrive).</p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={quietEnabled}
            aria-label="Enable quiet hours"
            className="switch"
            onClick={() => setQuietEnabled((v) => !v)}
          >
            <span className="switch-knob" />
          </button>
        </div>

        {quietEnabled && (
          <div className="grid-2" style={{ maxWidth: 420 }}>
            <div className="field">
              <label htmlFor="quiet-start">Quiet Start</label>
              <input
                id="quiet-start"
                type="time"
                className="input"
                value={quietStart}
                onChange={(e) => setQuietStart(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="quiet-end">Quiet End</label>
              <input
                id="quiet-end"
                type="time"
                className="input"
                value={quietEnd}
                onChange={(e) => setQuietEnd(e.target.value)}
              />
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
