# Demo script (M9)

A 5-minute live demo of the bot on a test server. Every expected outcome below is checked by `DemoScriptTests` (run: `./mvnw test -Dtest=DemoScriptTests`): if the bot's behaviour changes, that test fails before the demo does.

## 1. Setup (before recording)

1. Create a test server with the channels and roles of the fixture guild (`contracts/fixtures/guild.json`):

   | Channel | Visible to | Note |
   |---|---|---|
   | #general, #announcements, #design, #random | everyone | |
   | #backend | engineer, pm | |
   | #devops | engineer | |
   | #incidents | engineer, pm, moderator | |
   | #leads-private | moderator, pm | private |
   | #hr-private | pm | private, **not included** in the bot |

2. Use five test accounts, one per persona, with these roles and `/attention setup` choices:

   | Persona | Roles | Interests (topics · channels · event types) |
   |---|---|---|
   | p-backend | engineer, oncall | backend, api, redis, postgres · #backend, #incidents HIGH, #random ignored · incidents, requests, tasks, releases, security |
   | p-devops | engineer, oncall | kubernetes, aws, deploy, monitoring · #devops, #incidents HIGH, #design ignored · incidents, security, releases |
   | p-designer | design | design, ui, accessibility · #design HIGH · meetings, decisions, deadlines, requests; **mutes kubernetes**; follows p-pm |
   | p-moderator | moderator | community, events, hackathon · #announcements, #leads-private HIGH · announcements, events, security |
   | p-pm | pm | release, roadmap, customer · #announcements, #leads-private HIGH · decisions, deadlines, releases, incidents; **digest-only** |

   Plus one account that never opts in (gets nothing, ever) and one that paused the bot.

3. Start the bot (`docker compose --profile app up -d` or `./mvnw spring-boot:run`, see [README](../README.md#run-modes-and-operations)), run `/admin setup` and either include every channel except #hr-private, or click **Read all channels** (private channels such as #hr-private are skipped by default).
4. Open the five DM windows side by side.

## 2. Scenes

Times are from message to DM in the test run; on a live server, add Discord's own delivery time.

| # | Who posts, where | Message | Expected | Why (shown by the bot's **Why?** button) |
|---|---|---|---|---|
| 1 | paused engineer, #incidents | *Production Redis is down, checkout API returning 500 errors for everyone* | **DM now** to p-backend, p-devops, p-pm. Nothing for p-designer (can't see #incidents) or p-moderator (not interested in incidents) | critical incident · topic redis/api · channel #incidents HIGH. The PM gets it because they follow incidents and it is critical |
| 2 | p-backend, #random | *lol this meme about kubernetes is too real* | **No DM** to anyone. p-devops: suppressed | casual chatter: no event, no urgency |
| 3 | p-backend, #announcements | *Hackathon registration closes in 20 minutes! Sign up now* | **DM now** to p-moderator. p-pm: digest (deadline, not critical; digest-only). p-designer: inbox | deadline · topic hackathon · "in 20 minutes" raises urgency |
| 4 | p-pm, #design | *@p-designer please review the onboarding mockups by Friday* | **No DM** to p-designer (suppressed): Discord already pinged them; the bot never double-pings. p-backend: inbox | direct mention → Discord's own notification wins |
| 5 | p-moderator, #leads-private | *We decided to delay the v2.4 launch by one week because of the payment bug* | p-pm: **daily digest**. Nobody else (private channel) | decision · topic release · not urgent |
| 6 | p-pm, #design | *Workshop on Kubernetes basics next week, sign up if you want a seat* | Nothing for p-designer (muted kubernetes). p-moderator: digest, p-backend: inbox | muted topic always wins |

## 3. Lifecycle (live only, 1 minute)

Each step is covered by a test in `LifecycleTests` / `PersonaDemoTests`:

1. **Delete before send:** post a sev1 message and delete it at once: no DM leaves (`deleteCancelsPendingDmsImmediately_F6`).
2. **Edit that escalates:** post *"redis latency looks a bit high"*, then edit it to *"redis is down, checkout failing"*: one *Updated:* DM (`editThatEscalatesSendsOneUpdate`).
3. **Not useful:** click **Not useful** on a DM → pick a reason → the bot *suggests* a settings change; nothing changes until **Apply** (`feedbackOnlySuggestsAndChangesNothingUntilApplied_V_FB_03`).
4. **Access revoked:** remove p-pm's role, post an incident: p-pm gets nothing (`accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07`).
5. `/attention inbox`, `/attention why <link>`, `/attention forget`: forget removes every row about the member (`forgetAlsoDeletesDecisionsDeliveriesAndFeedback_V_PRIV_03`).

## 4. Closing numbers (from the reports)

- Decision latency p95 **5 ms**, first DM ≤ **328 ms** at 100 messages/s ([benchmark report](benchmark-report.md)).
- On the 1,000-message corpus: **94.5 %** of need-to-know reached; push precision **0.902** vs **0.515** for a keyword bot (`CorpusPipelineTests`).
- Zero messages shown to anyone who can't see the channel (corpus hard rules + permission tests).
