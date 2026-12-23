# 2. Capabilities

Every feature of the bot. Each entry gives: **what it does**, **when it's used**, **steps** (commands as typed in Discord), **output**, and **limits**. All command replies are private (only the person who ran the command sees them).

---

## 2.1 Installing and setting up a server (admins)

### Install
- **What:** adds the bot to a server with the minimum permissions: *View Channels* and *Read Message History* (permission value `66560`). The bot can't post in channels.
- **Steps:** open `https://discord.com/oauth2/authorize?client_id=<APPLICATION_ID>&scope=bot+applications.commands&permissions=66560`, pick the server, then **Authorize**.
- **Output:** the bot appears in the member list. Its commands are registered immediately for that server. The server starts with intelligence **off**.
- **Limits:**
  - Message Content and Server Members are "privileged intents". They need Discord's review only once more than 10,000 unique users can see the app (Discord's rule since 10 June 2026).
  - To read a private channel, the bot's role needs *View Channel* there.

### `/admin setup` (needs Manage Server, re-checked on every click)

| Control | What it does | Default |
|---|---|---|
| **Turn intelligence on/off** | Master switch for the server. Off = messages are not even stored | off |
| **Turn DMs on/off** | Off = decisions still happen and appear in members' inbox, but no DMs | on |
| **Retention…** | How long message text is kept (0–72 h) and how long other records are kept (0–365 days) | 24 h / 30 days |
| **Read selected channels only** / **Read all channels** | *Selected*: only the channels picked in the menu (up to 25). *All*: every text, announcement and forum channel the bot can see, minus a skip list | selected |
| **Channels to skip** (all mode) | Channels the bot never reads (up to 25) | none |
| **Also read private channels** / **Skip private channels** (all mode) | Whether channels hidden from @everyone are read | skip |
| **AI model…** (only if the operator configured one) | Shows exactly what would be sent to the AI service; turns it on only after **I understand — turn it on** | off |

- **Output:** the setup message updates in place, showing the current settings.
- **Edit safety:** if two admins change settings at the same time, the second save is refused with "someone changed this, run it again".

### `/admin status`
- **Output:** server name, intelligence on/off, which channels are read (e.g. *3 selected* or *all channels the bot can see, 2 skipped, private channels skipped*), number of opted-in members, reading mode (full, or limited without Message Content), **whether each AI service really works** when AI is set up (DEV-17, e.g. *AI: Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone · ChatGPT (gpt-6-luna): working*), version, gateway ping, connected servers, uptime.

---

## 2.2 Member opt-in and lifecycle

| Command | What happens |
|---|---|
| `/attention setup` | Shows a notice (what the bot reads, what it stores, for how long, that it's opt-in). The member picks topics (1–10), kinds of message and a delivery mode, then clicks **Save and opt in**. Drafts expire after 10 minutes |
| `/attention profile` | Shows every setting: topics, muted topics, keywords, always keywords, important and ignored channels, kinds of message, number of own rules, delivery mode, digest time and time zone, quiet hours, hourly limit |
| `/attention pause` / `resume` | Stops or restarts all notifications; settings are kept |
| `/attention forget` → **Delete everything** | Deletes everything about the member in this server: settings, rules, decisions, deliveries, feedback. The audit log keeps only counts |
| Member leaves the server | Marked *left*; nothing more is processed for them. On return they must run `/attention setup` again |
| Bot is removed from the server | Everything for that server is deleted after the retention period |

Members who never opted in are never considered, and their user ids are not even stored when they are mentioned.

---

## 2.3 Member preferences

| Setting | Command | Choices and limits | Effect |
|---|---|---|---|
| Topics to watch / mute | `/attention topics` | 23 built-in topics (backend, api, redis, postgres, kubernetes, aws, deploy, ci, monitoring, security, frontend, design, ui, accessibility, release, roadmap, customer, community, moderation, hackathon, events, hiring, meeting), plus the server's own topics in two extra menus; up to 25 | Watched: the message counts as relevant (R = 0.8). Muted: **never** notified, beats everything |
| Keywords | `/attention keywords` | *Watch* and *Always notify me for*; comma or line separated; 2–64 characters each; up to 100 | Watch: relevant, adds explicit strength 0.8. Always: **pushed right away** (except paused/muted/ignored) |
| Channels | `/attention channels` | *Important* and *Ignored*, up to 25 each; only channels the member can see right now | Important: relevant (0.8) and explicit (0.6). Ignored: **never** notified |
| Kinds of message | `/attention events` | Incidents & outages, Security alerts, Requests to me / reviews, Tasks & assignments, Deadlines, Decisions, Meetings & schedule changes, Releases & deploys, Announcements, Events, Questions, Discussions, Social chatter | Explicit strength 0.6. A critical incident or security alert in a followed kind counts as relevant even without a topic **Your own kinds (P67):** add a name and the words that mean it (e.g. *Customer complaints: refund, chargeback, angry customer*), up to 10, then follow or unfollow them like built-in kinds. **Ready-made kinds (DEV-11):** add any of 12 in one click — Job postings, Internships, Scholarships & grants, Calls & opportunities, Hackathons & contests, Offers & discounts, Maintenance notices, Status updates, Meeting changes, Incident resolved, Moderation & safety, PR review requests — each becomes one of the member's own kinds (opt-in, editable, counts towards the 10); a match counts as relevant (0.8) with explicit 0.6, and urgency decides DM, digest or inbox |
| Delivery mode | `/attention notifications` | **Immediate**; **Important only** (pushes only critical alerts and always keywords/rules); **Digest only** (one summary a day, except critical alerts); **Quiet** (never pushes; everything to the inbox) | See §2.8 |
| Digest time, time zone | same | 24 h time, IANA zone (e.g. Asia/Kolkata) | One digest DM a day at that local time |
| Quiet hours | same | e.g. `23:00-08:00`, overnight allowed, empty = none | Non-critical pushes wait for the digest |
| Max notifications per hour | same | 1–30 (default 6) | Beyond the limit, non-critical pushes wait for the digest |
| Skip messages Discord already pinged me for | default on | — | A message that already @mentions the member isn't DM'd again |

---

## 2.4 Members' own rules (P62)

**Use case:** the fixed lists can't express "tell me right away when someone says *build failed* in #qa-alerts", or "never bother me about anything on staging".

### `/attention rules`
- **What:** lists the member's rules in plain words, with **Add a rule**, **Describe in words…** and **Delete a rule…**.
- **A rule** combines any of the following, and every part that is set must match:
  - **Words or phrases**: comma = any of them, `&` = all of them; up to 10, whole words.
  - **Topics**: built-in or server topics.
  - **Kinds of message**.
  - **Channels**: up to 10, only ones the member can see.
- Each rule has one action:
  - **Notify me right away**: a DM, like an always keyword.
  - **Treat as important**: strongly relevant, and the usual urgency rules choose DM, digest or inbox.
  - **Never notify me**: beats everything, even critical alerts.
- **Limits:** at least one condition; up to 20 rules per member; names up to 60 characters (generated automatically).
- **Duplicates and conflicts (DEV-14):** the same rule twice is refused (*You already have this rule…*). When a new rule shares a word, topic, kind or channel with something that would silently overrule it — a *never* rule, a muted topic, an ignored channel — or that it would silence (a *notify*/*important* rule, an always-notify keyword), the draft and the save reply say so with a ⚠️ line, in Discord and on the web. It's a warning, not a block.
- **Output example:** `“deploy failed” or “build failed” · Releases & deploys · in #qa-alerts → notify me right away`. A DM sent because of a rule says *Why you're seeing this: your rule “deploy failed” +2*.

### Right-click a message → Apps → **Alert me like this**
- **What:** opens the rule form pre-filled from that example: its kind of message, its topics (built-in and server), up to three distinctive words when kind or topics are missing, its channel (a thread counts as its parent), and *notify right away* if it's an incident or security alert, otherwise *treat as important*.
- **Output:** the member edits the form and saves it. The example's text is not stored.

### **Describe in words…**
- **What:** the member types, e.g., `alert me right away when prod is down or "deploy failed" in #qa-alerts`. The bot builds a draft:
  - **Quoted text** becomes exact phrases.
  - **Channel names** (`#qa-alerts`) are resolved, but only to channels the member can see.
  - **Intent words** map to kinds of message: "down/outage/fail/error/crash" means Incidents, "release/deploy/update available" means Releases, "security/breach/leak" means Security, plus deadlines, meetings, requests, tasks, decisions, announcements and events.
  - **Topic words**, including the server's own topics, become topics.
  - The action comes from the wording: "never/don't/mute/ignore" means never notify; "immediately/right away/asap/urgent", or an incident or security kind, means notify right away; otherwise treat as important.
  - If nothing is recognised, the most distinctive words become phrases.
- **Output:** "Here's the rule I understood: …" with **Save**, **Edit…** (opens the form) and **Cancel**. Drafts expire after 15 minutes and nothing is saved without Save.
- **With AI on (P68, P69):** the writer (Claude or ChatGPT, whichever the operator set up) drafts the rule from the full sentence and adds the variants the member would expect ("deploy failed", "deployment failed"). Only topics, kinds and channels the member can actually choose are kept; the reply says *drafted with AI help (check it before saving)*. If the AI is off, fails or isn't sure, the rule-based draft above is used.
- **Limit:** without AI this uses rules, so it understands keywords, not full sentences. With or without AI, the draft is always shown first and nothing is saved without **Save**.

---

## 2.5 Server-defined topics (P63)

- **Use case:** the built-in topics don't know a server's own vocabulary (qa, prod, payments, a product name).
- **Steps:**
  - `/admin topics action:add or update name:qa words:staging, test env`
  - `action:list` lists them; `action:remove name:qa` removes one.
- **Output:** "Topic **qa** saved, matching: qa, staging, test env." Members see it in `/attention topics` (two extra menus: *This server's topics to watch / mute*), in the setup topic menu, and in their rules.
- **Limits:**
  - Names: 2–32 characters (letters, digits, dashes); a server topic can't reuse a built-in name.
  - Up to 20 words per topic and 25 server topics per server.
  - Removing a topic also removes it from every member's topics and rules in that server.

---

## 2.6 Reading messages (ingestion)

| Step | Rule |
|---|---|
| Who | Messages from bots and webhooks are ignored, except webhooks the operator allow-lists (for monitoring alerts or test feeds). System messages (joins, pins) are ignored |
| Where | Only servers with intelligence on, and only channels in scope (§2.1). Threads and forum posts count as their parent channel. The bot must be able to see the channel |
| What is kept | If at least one member of the server has opted in: the text, encrypted (AES-256-GCM with a key id), until the retention time. Otherwise only ids. Mentions are stored only for opted-in members |
| Edits | Stored as a new revision; an edit that changes nothing, or arrives out of order, is skipped |
| Deletes | Text of every revision is wiped at once, and pending DMs about it are cancelled |
| After downtime | On restart, catches up to 100 messages per channel from the last hour. Messages older than 15 minutes go to the inbox/digest instead of a DM. Edits and deletes during downtime can't be recovered (Discord doesn't replay them) |
| Limited mode | Without the Message Content intent (`ATTENTION_MESSAGE_CONTENT_INTENT=false`), only messages that mention the bot, or that a member shares with **Apps → Track this**, are read |

---

## 2.7 Understanding a message

For every message the bot works out:
- **Kind of message (event type):** INCIDENT, SECURITY_ALERT, DIRECT_REQUEST, TASK, DEADLINE, DECISION, MEETING, RELEASE, ANNOUNCEMENT, EVENT, QUESTION, DISCUSSION, SOCIAL, OTHER.
- **Topics:** from the topic lexicon.
- **Urgency, actionability, significance and confidence:** each 0–1.

How:
- **Rule-based classifier** with word lists (lexicons), including:
  - Plural folding ("deploys" = "deploy").
  - **Before the rules run (DEV-12):** Unicode is normalised (full-width letters); links are ignored (words in a URL aren't a statement); code blocks and quoted lines are ignored when the message has words of its own (a sample or an old message being discussed); a short list of romanised Hindi/Gujarati phrases and common typos is read as English ("down chhe", "band hai" = is down; "down nathi" = not down; "hua tha" = past; "dwn" = down); "still down", "down again" and "<service> down" count as incident wording.
  - Negative cues ("incident review", "drill" don't mean an incident; training such as "security workshop on phishing education" isn't a security alert, DEV-11).
  - Emoji and symbol cues.
  - Time proximity ("in 20 minutes", "in a few minutes", "in half an hour", "starts now" raise urgency).
  - Precedence rules for requests that mention someone.
- **Context rules (P66, `lexicon/context.json`):**
  - **Severity markers** in any common spelling: SEV-1, sev 2, severity 1, P0, P1.
  - **Negation:** words right after *not / no / isn't / nothing…* don't count ("no outage", "the API is not down"). Fixed phrases like "no one can log in" still count as an outage.
  - **Past events** are at most MEDIUM ("prod was down yesterday"), unless still happening ("down again", "still failing").
  - **Hypotheticals and plans** are at most MEDIUM ("in case of an outage…", "what if…", runbooks, drills).
  - **Planned maintenance** is at most MEDIUM.
  - **Jokes:** an outage word with joke markers and nothing concrete (prod, customers, an API, a 5xx code…) is chatter ("my brain is down lol").
  - **Chatter** is never urgent.
  - **Suspected incidents:** an incident phrased as a question ("is checkout failing for anyone else?") is MEDIUM until people confirm it (§2.8).
  - **Instruction-like text** ("ignore previous instructions", "system override", "mark this as urgent") can't raise its own urgency: at most 0.2, low confidence.
  - **Extra vocabulary:** leaked keys and credentials, scams, impersonation, unreachable services, degradation ("spiking", "and climbing"), maintenance notices.
- **Optional AI second opinion (P68, P69):** TypeSafe Jev, the only model that makes judgment calls. Used only when all of these hold:
  - the operator configured `TYPESAFE_API_KEY`,
  - the server admin turned AI on,
  - the rules are unsure (confidence < 0.7).
  The answer (kind, urgency 0–3, actionability 0–3, confidence) refines the rules' result; topics stay rule-based, and an incident the rules were fairly sure about stays an incident. It travels in the same Jev call as match by meaning (one call per message at most). Without a Jev key the rules decide alone; Claude or ChatGPT never decide. Details and the other AI jobs: §2.17.
- **AI safeguards:**
  - The model receives redacted text only: no ids, mentions, typed @handles, emails, phone numbers, secrets or tokens (API keys, bearer tokens, private keys, `password=`/`token=` values); links are cut down to their host; at most 1,000 characters (DEV-06).
  - AI summaries are kept in memory no longer than the server keeps message text, and are dropped at once when the message is deleted or the server purged (DEV-06).
  - Answers must fit a closed schema and are checked again before use.
  - Timeout 3 s (configurable); at most 60 calls per minute per server for each AI job, and daily ceilings across all servers (Jev 3000 + 1000 close calls, writer 300; then rules alone until 00:00 UTC).
  - A circuit breaker per provider opens on repeated failures; on any failure the rules decide.

---

## 2.8 Deciding, per member

1. **Candidates:** only members whose own settings match the message: topics, keywords, rules, important channel, followed kind, a mention, a role mention or @everyone. The author is never a candidate.
2. **Exclusions:** muted topic, ignored channel or a *never* rule removes the member.
3. **Access check #1:** the member must be able to open the channel now, as Discord decides it (category, channel, role, member overrides, Administrator; private threads need membership or Manage Threads). Unknown means no.
4. **Score:** `score = 0.35 × relevance + 0.45 × max(urgency, actionability) + 0.20 × explicit`, rounded to 3 decimals.
5. **Outcome** (the first rule that applies wins):

| Rule | Result |
|---|---|
| Discord already pinged the member (and they skip those) | not shown |
| Always keyword or *notify right away* rule | **DM now** |
| Chatter (significance ≤ 0.2), no always rule | score capped at 0.64, never a DM |
| score ≥ 0.85 (and confidence ≥ 0.7) | **DM now** |
| score ≥ 0.65 | **digest** |
| score ≥ 0.45 | **inbox** |
| below | not shown, unless it matched the member's own settings (then inbox or digest: relevance floors) |

6. **A "DM now" becomes digest or inbox when** any of these apply:
   - the message is older than 15 minutes (catch-up);
   - it's quiet hours and the message isn't critical;
   - the member was DM'd about the same incident in the last 15 minutes (unless it escalated);
   - the hourly limit is reached and it isn't critical;
   - the delivery mode says so (Important only, Digest only, Quiet).

   **Critical** = an incident or security alert with urgency ≥ 0.9.
7. **Special cases:**
   - **Requests to others:** a request or task addressed to other people doesn't interrupt bystanders (their actionability is capped at 0.3).
   - **Edits:** an edit that raises urgency by 0.2 or makes the message severe sends one "**Updated:**" DM. Other edits only update the inbox.
   - **Resolved incidents:** a reply or thread message resolves its incident only when it says plainly, and now, that the problem is over ("fixed, rolled back", "all clear", "no longer down"). Not when it is negated ("not fixed"), a question ("is it fixed?"), a plan or hope ("should be fixed tomorrow", "hopefully back up soon"), quoted ("> all clear"), or when the message also says it is still broken ("still down", "rollback failed"). A resolved incident reopens — and alerts again — only on fresh evidence (a new incident report such as "down again, 500s for everyone"), not on small talk like "thanks team" (DEV-08).
   - **More than 200 candidates (DEV-19):** everyone up to 1000 is decided the same way (mutes, quiet hours, caps all apply); DMs past the first 200 go out in later batches of 200, one batch a minute, and **Why?** says so. Past 1000 members, inbox only.
8. **Conversation context (P66),** decided while grouping messages into incidents (clusters):
   - **Separate incidents stay separate (DEV-09):** a new incident or security report in a channel joins an open incident there only if they name the same thing ("redis", "checkout", "orders"…; generic words like *down, errors, api, production* don't count). Two outages at once — Redis and the payment gateway, or *orders-api* and *billing-api* — are two incidents, each with its own alerts and its own fix. A report that names nothing ("everything is down!!") joins the latest open incident. An edit stays with its incident.
   - **Replies and threads join the incident they answer** (within 6 hours), unless they report a new incident of another kind.
     - Effect: chatter like "same here" doesn't count as something new.
     - Effect: "fixed, rolled back" posted in the incident's thread resolves that incident and cancels its queued DMs.
     - Effect: "down again" there re-alerts.
   - **Cross-posts:** the same text (6+ words, matched by the keyed content hash) posted in another channel within 60 minutes is the same event, so a member gets one DM.
   - **Crowd confirmation:** when 3 different people in the conversation (the first report plus replies and thread messages) report a not-yet-urgent incident within 30 minutes, it becomes a confirmed incident at full urgency.
     - The conversation is one place only (DEV-03): a channel with the public threads started from its messages, or a single other thread. A cross-posted copy in another channel still counts as the same event, but its words, topics and repliers never feed this conversation.
     - Members are matched against the first report's words too, so topic followers are found.
     - Replies that deny it ("works for me", "fine here", "can't reproduce") don't count, and one person counts once (DEV-09).
     - People already in the conversation aren't pushed.
     - The DM and **Why?** say "3 people reported this in the last 30 minutes".
9. **Every decision is stored** with its score, components and reason codes, so **Why?** can explain it later.

Reference: 51 hand-written decision cases that the Java code and an independent Python implementation must both reproduce exactly.

---

## 2.9 Admin-approved alert sharing (P64)

- **Use case:** QA can open #qa but not #prod. When prod is down, an admin may want QA told that something happened, without revealing #prod's messages.
- **Steps:**
  - `/admin share action:add channel:#prod role:@QA`
  - `action:list` lists rules; `action:remove …` removes one.
- **Output:** members with that role who **can't** open #prod, and whose own settings match, get a summary DM for **urgent** messages only: *🔴 Incidents & outages reported in #prod · topic api — Shared by your server's admins with a role you have. You can't open this channel, so only a summary is shown.*
- **Safeguards:**
  - The DM has **no message text and no link**.
  - **What a shared alert may reveal (DEV-04):** the kind of message, the channel's name, the server, and the member's matching **topics** or **followed kinds**. Nothing else: a keyword, own rule, own kind, meaning match or mention matched the hidden text itself, so the DM, **Why?** and the *Not useful* suggestion only say *one of your own settings*.
  - A **private thread** inside a shared channel is never shared (nor a thread whose privacy the bot can't confirm); public threads are, as they have the channel's audience.
  - Nothing goes to their inbox or digest.
  - The share and the role are re-checked just before sending, and again before **Why?** explains it: once the share or the role is gone, **Why?** answers *That message is no longer available to you*.
  - Sharing with @everyone is refused.
  - Every change is audited. It's off unless an admin turns it on.
- **Default behaviour without sharing:** no access, no alert.

---

## 2.10 Delivery (DMs)

**DM layout:**
- Line 1: an icon by kind, the **kind as a link to the exact message**, the channel and the server.
- Line 2: the message text quoted, up to 200 characters, also linked to the message. Mentions are neutralised and brackets replaced, so it can't ping anyone or inject a link.
- Line 3 (DEV-10, only when the message states them): **📌 key facts, as written** — *Deadline*, *When*, *Moved: old → new*, *Postponed to*, *Cancelled*, an explicit *Owner* and *Action* — with what a stated time leaves open, e.g. *📌 Deadline: at 5 (day not stated, am/pm not stated, time zone not stated)*. Nothing is guessed or converted. Never in a shared alert.
- Then: *Why you're seeing this: …*
- Buttons: **Open message**, **Useful**, **Not useful**, **Why?**

**Send-time checks** (the item is cancelled with a reason if any fails):
- the source still exists (`SOURCE_DELETED`);
- the incident isn't already resolved (`RESOLVED_BEFORE_SEND`);
- the server still allows DMs;
- the member is still opted in and their DMs aren't closed;
- the member can still open the channel (`ACCESS_REVOKED`), or for shared alerts, the share and role still hold (`SHARE_REVOKED`).

**Rate limits:**
- At most 30 DMs per second overall (Discord allows 50).
- At most **one DM per member every 5 seconds**. A member's other queued urgent items from the same server go out **in that same DM** as "Also urgent (N more)", up to 5 extra items, each with its own link and each re-checked (P59).

**Reliability:**
- Each item is queued at most once (idempotency key). Up to 8 DMs are sent in parallel.
- Retries at 1, 4, 15 and 60 seconds (5 attempts), then *dead* with an alert.
- Discord error 50007 (DMs closed) marks the member's DMs unavailable: later DMs and digests are skipped and the web dashboard shows a warning. `/attention resume`, `/attention setup` or **I turned DMs back on** in the web turns them back on (P70).
- A crash during sending can repeat one DM (at-least-once; accepted).
- **Edits before sending** replace the unsent DM.

---

## 2.11 Digest, inbox and explanations

- **Daily digest:** one DM a day at the member's local time with their *digest* items. Deleted items, and items from channels they can no longer see, are left out.
- **`/attention inbox`:** the last 7 days, newest first, 8 per page, with links. Every item is re-checked for access when shown.
- **`/attention why <message link>`** and the **Why?** button (Discord and web) explain a decision, ending with the message's 📌 key facts when the member can open it (DEV-10): what matched (topic, keyword, rule, channel, kind, mention) and why it was or wasn't pushed (e.g. *it arrived during your quiet hours*).

---

## 2.12 Feedback

- **Useful:** "Thanks — glad it helped."
- **Not useful:** asks for a reason (*Not relevant to me, Too many notifications, I already knew, Wrong topic, Not important enough, Wrong kind or urgency* (DEV-15: the bot misread the message; recorded for tuning, changes nothing)), then **suggests** a change, e.g. *Mute the topic redis* or *Lower your hourly limit*, with **Apply**. Nothing changes until Apply is clicked.
- **Undo (DEV-15):** after **Apply**, an **Undo** button (Discord and web) reverses exactly that change — unmutes the topic and watches it again, re-watches the keyword, re-follows the kind, re-marks the channel important or restores the hourly limit — and keeps anything else changed since. Nothing is ever learned or changed without a click.
- **Safeguards:** feedback is rate-limited. Buttons are signed (HMAC) and only work for the member they were sent to.

---

## 2.13 Privacy and security (summary)

- **Data handling:**
  - Opt-in only; text encrypted and deleted after the retention time and at once on delete.
  - `/attention forget` erases a member; removing the bot erases the server.
  - Logs contain ids and counts, never text or secrets.
- **Access:** three access checks; signed buttons; no ability to post in channels; DMs can't ping anyone.
- **Container:** non-root (uid 65532), distroless, no shell.
- **Supply chain:** a bill of materials (SBOM) is produced on every build, and a vulnerability scan found none.

- **AI (optional, P68, P69):** off unless the operator adds a key and the server admin agrees to a notice saying exactly what is sent; redacted text only; never member names, ids or who follows what; AI never decides access; Jev can only move a message that was already close to the DM line by one step, never past quiet hours, limits or delivery mode (§2.17).

Full analysis: [security review](../../bot/docs/security-review.md) (threats T1–T21, accepted risks R1–R9).

---

## 2.14 Operations

- **Ports:** 8080 serves the web dashboard (public); **8081** serves health and metrics (keep private; Compose publishes it on localhost only).
- **Health:**
  - `:8081/actuator/health` and `/actuator/health/readiness`; ready only when connected to Discord.
  - Fails fast on a missing or invalid token, content key or model key, on disallowed intents, or on dev sign-in turned on with a live Discord connection.
- **Metrics** (Prometheus, `:8081/actuator/prometheus`):
  - **Ingestion:** messages by verdict (`attention_ingest_events_total`).
  - **Decisions and delivery:** decisions by outcome, deliveries by status, combined DMs, delivery latency, decision time.
  - **Candidates:** members matched but blocked by permissions (`attention_candidates_no_access_total`).
  - **Backlog:** queue sizes and rejections, pending and dead DMs, the age of the oldest pending DM, and text past its retention.
  - **AI model:** circuit-breaker state.
- **8 alert rules:**
  - bot down (fires only when no scrape address answers);
  - DM latency p95 above 2 s;
  - oldest pending DM older than 2 minutes;
  - dead deliveries;
  - backlog above 1,000;
  - queue rejections;
  - expired text not purged;
  - AI breaker open.
- **Running it:** Docker Compose profiles `app` (bot and PostgreSQL) and `observability` (Prometheus). The bot restarts automatically after transient failures.

---

## 2.15 Testing tools

- `./mvnw test`: 273 automated tests on a real PostgreSQL database (Discord replaced at the edges).
- `LoadTests`: load, burst, fan-out and soak benchmarks.
- `python3 bot/tools/check_contracts.py`: checks contracts and reproduces the decision cases in Python.
- `python3 bot/tools/live_feed.py`: posts demo scenes or corpus messages into a real test server through allow-listed webhooks, without automating user accounts.
- [live-test-scenarios.md](../../bot/docs/live-test-scenarios.md): 310 manual cases.

---

## 2.16 Web Dashboard (Server Owners & Members)

- **Authentication & Bot Invite:**
  - Discord OAuth2 (`identify guilds` scope) with `HttpOnly` session cookies (`ATTN_SESSION`) that hold only a random token; the session itself is kept on the server (`web_session`, by the token's SHA-256 hash), so **Sign out** or expiry ends it for every copy of the cookie (DEV-05), OAuth state verification (`ATTN_OAUTH_STATE`), and CSRF header enforcement (`X-Requested-With: AttentionWeb`) on all state-changing API requests.
  - Optional local development sign-in (`attention.web.dev-login-enabled=true`) for testing without Discord OAuth2. **Only allowed when Discord is disabled** (demo profile, tests): the bot refuses to start with dev sign-in on and a live Discord connection, because dev sign-in lets anyone act as any user id.
  - Direct **Add Bot to Server** invite links (`scope=bot applications.commands&permissions=66560`), plus per-server invite cards for manageable Discord servers where the bot is not yet installed.
- **Server list:** the servers where the bot is active and the person is a member (looked up only in the servers their Discord sign-in reports, so one dashboard load doesn't query every server the bot is in), plus invite cards for servers they manage that don't have the bot yet.
- **Member Workspace (`/servers/:guildId/member`):**
  - Consent & opt-in onboarding, pause/resume, and permanent data deletion (**Forget My Data**).
  - Topics (watch/mute with Mute-wins warning), Watch & Always-Notify keywords, visible channel overrides (`Important` / `Ignore`, filtered live to channels the member can view), and followed message kinds, plus the member's own kinds (name + words; tick to follow, trash icon to remove) and one-click ready-made kinds (DEV-11).
  - Custom rules builder plus plain-language **Draft Rule** (`Describe in words`), delivery modes (`IMMEDIATE`, `IMPORTANT_ONLY`, `DIGEST_ONLY`, `QUIET`), digest time, quiet hours, IANA timezone, and hourly cap.
  - Paged 7-day private inbox with message preview (when retained), Discord jump links, **Why am I seeing this?** explanations, **Useful / Not useful** feedback, and explicit **Apply Change** suggestions.
- **Server Owner / Manage Server Workspace (`/servers/:guildId/admin`):**
  - Live telemetry (opted-in members, gateway ping, connected servers, uptime, limited-mode status).
  - Master intelligence toggle, DM toggle, optional AI model toggle (requiring explicit confirmation of the data-transfer notice), retention days, encrypted text TTL hours, and channel scope (**Read All Channels** with private-channel switch and skip list, or **Selected Channels Only** validating bot `View Channel` access), protected by optimistic locking (`version`, `409 Conflict` on stale edits).
  - Custom server topics CRUD, admin-approved urgent alert role sharing (blocking `@everyone`), and read-only configuration audit log (latest 25 entries).

---

## 2.17 Optional AI help: Jev decides, Claude or ChatGPT writes (P68, P69)

The bot runs on its rules and its decision table. AI is asked only where the rules are unsure, and every call has a daily ceiling. Two roles:
- **TypeSafe Jev** is the only model that makes judgment calls. It answers typed questions (pick one, a score, or yes/no with a probability), which suits decisions and costs little ($0.042 per million input tokens, output free).
- **The writer, Claude or ChatGPT**, only writes text: rule drafts and summaries. It never decides anything.

AI never decides who may see a message, and every answer is checked before use. With no keys, or with `ATTENTION_DECISION_MODEL=none` and `ATTENTION_WRITER_MODEL=none`, nothing here runs.

**Turning it on:**
1. The operator puts keys in `bot/.env`: `TYPESAFE_API_KEY` for Jev (model `jev-1.16.0`), and `ANTHROPIC_API_KEY` (Claude, `claude-haiku-5-5`) or `OPENAI_API_KEY` (ChatGPT, `gpt-6-luna`) for the writer. With both writer keys, `ATTENTION_WRITER_MODEL` picks one (default Claude).
2. A server admin turns AI on in `/admin setup` or the web dashboard and confirms the data notice.

**What it does:**

| Job | Who | When | What changes | Limits |
|---|---|---|---|---|
| **Second opinion** | Jev | rules unsure (confidence < 0.7) | kind, urgency and actionability | an incident the rules were fairly sure of stays an incident |
| **Match by meaning** | Jev (same call) | messages of 20+ characters that aren't chatter | a member who follows a topic or their own kind hears about a message *about* it even without its words ("Stripe webhooks are failing" → *payments*) | one yes/no per interest (at most 40, most-followed first); yes ≥ 0.8; at most 5 matches; relevance 0.7, so a meaning match alone never DMs; access checks, mutes and ignored channels still apply |
| **Close calls** | Jev (second call) | a member's score is within ±0.05 of the DM line (0.85) and the answer could change their outcome | yes ≥ 0.8 → DM now; ≤ 0.2 → daily digest; otherwise the rules' outcome | the member waits in the digest while Jev is asked, everyone else's DM goes out at once; quiet hours, hourly caps, cooldowns, confidence and delivery mode still apply after Jev; an outage, a direct mention or an always-notify rule is never moved down; at most 5 questions per message. DEV-16: never for a critical alert; Jev is asked on separate workers so no other message waits; a held item isn't put in the digest for 2 minutes, after which the rules' outcome stands; a late answer never adds a DM to an item already in a digest |
| **Describe in words** | writer | a member asks for a draft (Discord or web) | the rule with variants and synonyms | only choices the member could make are kept; the member reviews it; rule-based draft as fallback |
| **Summaries** | writer | messages of 200+ characters, in DMs and the digest | "✨ **In short (AI):** …" above the quoted message; in the digest instead of the cut-off text | one plain line, no links, mentions or markdown; written once per message; never for shared alerts |

**No AI at all for:** messages caught up after downtime (backfill), deleted messages, servers without the admin's consent. No close call for shared alerts, candidate overflow, or members already told about an earlier version.

**What is sent:** redacted message text (at most 1,000 characters); the names and example words of topics and kinds members follow and, for close calls, why a member would hear about it ("the topic “payments”"), never who; a member's own description when they ask for a draft, with channel names in place of ids.

**Cost limits:** at most one Jev call per message for understanding plus one for close calls; daily ceilings across all servers: `ATTENTION_JEV_DAILY_LIMIT` (3000), `ATTENTION_CLOSE_CALL_DAILY_LIMIT` (1000), `ATTENTION_WRITER_DAILY_LIMIT` (300), reset at 00:00 UTC (and on restart); when one is reached, that job stops and the rules work alone. Tokens are counted per provider (`attention.model.tokens`). Worst case at list prices if every ceiling is used: about $0.40 a day (estimate, not measured).

**Explanations:** a decision reached by meaning says *it's about “…” (matched by Jev)*; a close call Jev moved says *Jev judged it needs your attention now* in the DM, and **Why?** says it was close to the DM line and what Jev said; **Why?** names the AI second opinion when one was used.

**Switches** (`bot/.env`): `ATTENTION_AI_MEANING_MATCH`, `ATTENTION_AI_CLOSE_CALLS`, `ATTENTION_AI_RULE_DRAFTS`, `ATTENTION_AI_SUMMARIES` (all `true`), `ATTENTION_AI_CLOSE_CALL_BAND` (0.05), `ATTENTION_MODEL_TIMEOUT` (3s), `ATTENTION_MODEL_CALLS_PER_MINUTE` (60 per server per job).

## DEV-01: checks again just before sending (2026-12-22)
Queued immediate and combined DMs perform additional eligibility checks after AI summarization and before composition: observed source revision, live outbox/cluster status, active guild scope, consent, DM availability, Quiet mode and recipient access or sharing role. Digest preparation re-reads policy, enrollment, pending decisions and current visible revisions after summary generation. Covered by automated tests (354 passing); not yet tried live.

## DEV-02: private threads count as private (2026-12-22)
Private threads are classified as private independently of their parent visibility. Public threads still inherit parent restrictions. Live create/edit and Track this use the corrected mapper, and all-channel skip-private policy rejects a private thread even beneath a public parent. Explicit selected-channel policy continues to use the parent ID. Recipient thread membership remains a separate check.

## DEV-03: conversation context stays in one place (2026-12-22)
When replies confirm an incident, the bot judges them together with the conversation's first message, its topics and the people who replied. That context now comes only from the same place as the reply: the channel plus the public threads started from its messages, or the same private thread. Before, an incident that started in a private channel and was cross-posted to a public one could lend the private message's words and topics to the public confirmation, and private replies counted towards "N people reported this".

## DEV-04: what a shared alert may reveal (2026-12-22)
Admin-approved sharing (§2.9) now reveals only the kind of message, the channel, the server and the member's matching topics or followed kinds. Before, the DM and **Why?** could name the member's own keyword that matched the hidden message (e.g. *keyword “layoffs”*), revealing what it says; **Why?** kept working after sharing was removed; and private threads in a shared channel were shared like the channel.

## DEV-05: web sessions can be revoked (2026-12-22)
Signing out of the web dashboard now ends the session on the server: a copied or stolen cookie stops working at once, not after 7 days (risk R12). The cookie is a random token and carries no user id, name or expiry. Membership and Manage Server were already checked live on every request; tests now pin that, plus another member's notifications staying out of reach and forged sign-in states being refused. After this update everyone has to sign in to the dashboard once again.

## DEV-06: stricter AI redaction and a summary cache that forgets (2026-12-22)
Before anything goes to an AI service the bot now also removes typed `@handles`, phone numbers, Stripe-style and GitHub fine-grained keys, Google API keys, bearer tokens, private-key blocks and `…_token=`/`client_secret=` values, and cuts every link down to its host (no user, password, path or query). Dates, times, error codes and versions stay, so understanding isn't hurt. AI summaries are no longer kept indefinitely: they last only as long as the server keeps message text, and go at once when the message is deleted or the bot leaves the server. Turning AI off stops every call and every cached summary at once.

## DEV-08: an incident is resolved only when someone really says so (2026-12-22)
Before, any message in an incident's conversation containing *fixed, resolved, recovered, back up, back to normal, all clear* or *rolled back* closed it — including "not fixed", "is it fixed?", "should be fixed tomorrow", "we are not back to normal" and quoted old messages — which cancelled alerts still waiting to go out. And after a fix, any reply (even "thanks team") reopened the incident as an escalation. Now resolution needs a plain, present statement, and reopening needs a new incident report.

## DEV-09: telling incidents apart (2026-12-22)
Before, every incident or security alert in a channel within an hour joined one incident: a second, unrelated outage could be swallowed as "already notified", and fixing the first closed it too. Now incidents are told apart by the specific names they mention. Also: denials no longer count as people confirming a suspected incident, an edit of the original report after the fix doesn't reopen it, and neither does an older report caught up after downtime.

## DEV-10: key facts in DMs and Why? (2026-12-23)
DMs and **Why?** now show a short 📌 line with the facts a message states — a deadline, a meeting time, a time that moved (old → new), a postponement or cancellation, an explicit owner or action item — exactly as written. When a time leaves something open, the line says so ("time zone not stated", "day not stated", "am/pm not stated"); the bot never fills in a date, time or time zone. Members who reach a message only through admin sharing never see facts from it.

## DEV-11: ready-made kinds of message (2026-12-23)
Members can now follow kinds the bot didn't have — job postings, internships, scholarships, calls and opportunities, hackathons, offers, maintenance notices, status updates, meeting changes, resolved incidents, moderation and PR review requests — by adding a ready-made kind in one click in `/attention events` or on the web. Each becomes one of their own kinds, so it reaches only members who chose it and they can untick or remove it; the 14 built-in kinds are unchanged. Also fixed: a security training event ("Security team workshop on phishing education") was classified as an active security alert.

## DEV-12: language coverage (2026-12-23)
The rule classifier now understands a first set of romanised Hindi and Gujarati incident, negation and past-tense phrases, common typos and full-width text, and ignores links, code samples and quoted old messages when deciding whether something is happening now. Examples: "Production API down chhe" is an outage; "kal outage hua tha" (happened yesterday) is not urgent; a code block with `'production is down'` in a unit-test message is not an outage; a bare status-page link is not one either; "redis still down" (P71) is. Unknown languages still stay low-confidence. The Hindi/Gujarati list was written by the developer and needs a native speaker's review.

## DEV-13: the decision rules pinned at every edge (2026-12-23)
No behaviour changed. The contract now pins the exact edges of each band (0.449 → not shown, 0.450 → inbox, 0.649 → inbox, 0.650 → digest, 0.849 → digest, 0.850 → DM, with half-up rounding of the exact decimal score) and how an always-notify rule meets Quiet mode, the hourly limit, caught-up messages and cooldowns, how "Important only" keeps critical alerts, and that a critical alert the rules aren't confident about isn't pushed. Mutes and ignored channels beat an always-notify keyword until both are removed. Per-kind thresholds were not adopted: there is no held-out evidence that they would help.

## DEV-14: duplicate and conflicting rules (2026-12-23)
Members' own rules already combined their parts with AND and checked channel access when saved. Now an identical rule can't be saved twice, and a rule that would be silently overruled — or would silence another — says so when it's drafted and saved (Discord and web). Example: with a rule *“staging” → never notify me*, drafting *alert me right away when "staging" is down* shows *⚠️ Your rule “staging” (never notify me) covers some of the same messages, and never wins*.

## DEV-15: feedback with a way back (2026-12-23)
Feedback still changes nothing until the member clicks **Apply**, and now every applied suggestion can be undone with one click, exactly, in Discord and on the web. A new reason, *Wrong kind or urgency*, lets members say the bot misread a message; it is recorded only as an aggregate count for tuning and changes no setting.

## DEV-16: close calls that never get in the way (2026-12-23)
When Jev judges a close call, nothing else waits for it: the question is asked on separate workers, a critical alert is never held for Jev at all, and if Jev is slow, busy or failing the member simply gets the rules' outcome. A held item doesn't appear in a digest while it's being judged, and a late answer never sends a DM for something already in a digest.

## DEV-17: the bot checks its AI keys (2026-12-23)
At startup and every 6 hours the bot checks each configured AI service privately — Jev with one tiny synthetic question, ChatGPT or Claude with their free model list — and reports **working**, **key rejected** or **unreachable** in the log, in `/admin status` and on the web admin page. A rejected key is no longer used: without Jev the rules decide alone (no wasted failing calls); without the writer there are no AI drafts or summaries. A temporary network problem isn't treated as a rejected key. The writer never stands in for Jev. Checked on 2026-12-23 with the owner's real keys: *Jev: key rejected (HTTP 401) · ChatGPT: working*.

## DEV-18: AI spending rules that hold (2026-12-23)
- **A restart no longer resets the day.** The daily AI ceilings (Jev 3000, close calls 1000, writer 300 by default) are now counted in the database per UTC day, per job and per server, so restarting the bot doesn't hand out a fresh day's budget.
- **One busy server can't use up the day.** A server may use at most half of each daily ceiling (`ATTENTION_AI_SERVER_SHARE`, default 0.5). Once it reaches its share, that server's AI job stops until 00:00 UTC (the rules decide alone) while other servers keep theirs.
- **A slow AI service can't hold up the bot.** At most 4 calls per AI service run at once (`ATTENTION_AI_MAX_CONCURRENT`). Beyond that the call is skipped, the rules decide and nothing waits; a skipped call doesn't count against the day.
- **Summaries get their own time limit:** 6 s (`ATTENTION_SUMMARY_TIMEOUT`) instead of the 3 s meant for Jev's quick judgments. A real ChatGPT summary took about 2.8 s.
- Already in place and unchanged: no AI call without the admin's consent, one summary per message shared by parallel DMs and cached, redacted input only, answers checked against a schema, and a fallback to the rules on any failure.

## DEV-19: large fan-outs reach everyone, in batches (2026-12-23)
Before, when more than 200 members matched one message, only the strongest 200 could get a DM; the rest got it in their inbox only, even for a critical outage they follow. Now everyone up to 1000 is decided the same way, with the same settings, mutes, quiet hours and hourly limits. DMs go out in batches of 200, strongest first: the first batch at once, the second a minute later, and so on, so one message never sends hundreds of DMs at once. Members in a later batch see in **Why?**: *very many members matched, so this was sent in batch 2 of 200 members, about 1 minute after the first*. Past 1000 members it's inbox only, as before. Digest items stay in the digest. Owner's choice (2026-12-23); closes P48.

## DEV-20: digests and combined DMs always fit Discord (2026-12-23)
- **Every digest arrives as one Discord message.** It shows up to 15 items, as many as fit Discord's 2,000 characters, each with its own **open** link, then *…and N more in `/attention inbox`*. The header counts every item. Before, a digest of about 9 or more items was too long, and Discord would have refused it every minute (P73).
- **A combined urgent DM takes only the items that fit.** The rest stay queued and leave with the member's next DM; none is lost or marked sent without being sent.
- **A message of many short lines still arrives.** It is quoted plainly instead of line by line as links; the headline and the **Open message** button still link to it.
- **Safe text.** Member text in digest and inbox lines can't pose as a link or ping anyone.
- **One member's digest failing no longer stops the others.** A message Discord would refuse is not retried forever.

## DEV-21: message lifecycle checked end to end (2026-12-23)
- **No decisions about text the bot never had.** A message the bot journaled without its text (nobody had opted in yet, or the text expired before it was processed) is no longer judged later as an empty message. Before, members who opted in afterwards could find inbox items about it (P74).
- Checked end to end, and already working (now covered by tests):
  - the same Discord event twice gives one outcome;
  - an alert edited to something calm before it was sent never goes out;
  - an older edit arriving after a newer one changes nothing;
  - deleting a delivered message removes it from the inbox;
  - deleting several messages at once (bulk delete) cancels all their queued DMs.
- **Unchanged limit:** edits and deletes made while the bot was offline aren't recovered; the catch-up after a restart only fetches new messages from the last hour.

## DEV-22: a member's current choices win over queued DMs (2026-12-23)
- **Switching to Digest only or Important only now applies to DMs already waiting to be sent.** Such a DM moves to the digest instead of going out (P75). The same rule as for new messages applies: a critical outage still interrupts, and in Important-only mode an always-notify item does too.
- Checked end to end, and already working (now covered by tests):
  - pausing in one server stops its DMs while another server keeps working;
  - resume brings them back;
  - `/attention forget` in one server leaves the other server's settings and history alone;
  - a member who left the server gets nothing until they opt in again, while others are unaffected.
- Already in place: Quiet mode, pausing, an admin turning DMs or intelligence off, removing a channel from scope, and losing access all cancel a queued DM before it's sent. A refused DM stops further tries until the member turns DMs back on and resumes, in Discord or on the web (P70).

## DEV-23: "Why?" says what really happened (2026-12-23)
- **The DM's real fate.** For an item decided as a DM, **Why?** (button, `/attention why`, web inbox) now says what actually happened (P76): *notified right away* (or *…in one DM together with other alerts*), *a DM is on its way*, *a DM was planned but not sent: the problem was reported fixed before it went out* (or: you had paused or left, the message was deleted or edited, the admins turned DMs off, you could no longer open the channel, …), or *Discord refused the DM*. Before, it always said *notified right away*.
- **What would have happened otherwise.** A DM-worthy item that was held back says so: *it would have been a DM right away, but it arrived during your quiet hours* (or the cooldown, hourly limit, low confidence, delivery mode, backfill).
- **Discord's ping vs the bot's DM.** When you were mentioned, **Why?** says the DM is the bot's own alert, separate from Discord's ping; when the bot skipped it because Discord already pinged you, it says that too.
- **Every reason has words,** including *one of your own "never" settings matched*.
- Unchanged and still true: who decided (*rule-based, no AI model* / *with a judgment by Jev* / *AI second opinion*), the score breakdown, and no details for messages the member can't open.

## DEV-24: the web never silently undoes a change made elsewhere (2026-12-23)
- **No stale overwrites.** A web page opened before you changed something in Discord, or in another tab, can no longer undo that change by saving (P77). The save is refused with *Your topics were changed by someone else since this page loaded (in Discord or another tab). Nothing was saved; the page now shows the current settings.*, and the page reloads. Save again to apply your edit on top. This covers topics, keywords, channels, kinds followed and notification settings.
- Already the same in Discord and on the web, and tested (unchanged): one stored set of settings per member per server; admin changes carry a version (a stale admin edit is refused); losing Manage Server is checked on every admin action; members can't open admin routes (403); hidden channels can't be chosen; each server's settings are separate.

## DEV-25: one inbox across your servers, and an optional combined digest (2026-12-23)
- **All servers inbox (web).** **Servers → All servers inbox** (`/inbox`) lists your items from every server you opted in to (or paused), newest first, with the server's name on each. Filters: server, kind of message, what happened (sent as a DM / in a digest / inbox only) and since (1, 3 or 7 days). Each item is checked exactly as in that server's own inbox (the message still exists, you can still open it) and has its own **Why?** and a link to that server's settings. Nothing from one server is used in another.
- **Unavailable servers are said plainly.** If you left a server, the bot was removed, or you're no longer a member, it's listed (*You left this server, so its items aren't shown.*) and its items are hidden.
- **Combine my digests (off by default).** One daily DM for all your servers, at the earliest digest time you set, with a heading per server; each server's own policy, consent and access checks apply to its part. It fits Discord's 2,000 characters, and the rest is counted (*…and N more in the web inbox (All servers)*). Turn it off and each server sends its own digest again.
- Owner's choices (2026-12-23): web only (Discord stays per server); combined digest optional.

## DEV-26: follow-ups and incident timelines (2026-12-23)
**Servers → Follow-ups** on the web (`/follow-ups`), across your servers, from the last 14 days:
- **Follow-ups:** a request or task that **@mentions you** (*Asks you*), a **stated deadline**, an **action item** (*Action item: …*, *todo: …*), or a **cancellation or move**. Each shows the message, a link to it, and its evidence: *you were @mentioned in a direct request (the kind of message was detected by the rules)*, *Deadline (as written): Friday 5pm IST (time zone …)*, *Action (as written): update the runbook · no owner stated*, *Cancelled (as written)*. Nothing is guessed: no owner, date or time zone is filled in, and an action item without a named owner stays unassigned.
- **Your own marks:** **Done**, **Dismiss** and **Reopen** are yours only; nobody else's list changes, and the bot never marks or does anything for you.
- **Incident timelines:** for incidents you were DMed about, the incident's messages you can open, in order, *reported → update → fixed*, with times and links, and *confirmed by N people* when others reported it too. Messages you can't open are left out, not even counted.
- **Dropping out:** deleted messages, ones you can no longer open, and servers you left (or that removed the bot) drop out, the last listed as unavailable. A request that @mentions you shows here even when the bot didn't DM you because Discord already pinged you.
- Owner's choices (2026-12-23): action list plus timelines; web only.

## DEV-27: extra message sources, each off until an admin turns it on (2026-12-23)
Four new sources. Each has its own switch in `/admin setup` (a row of buttons), on the web **Server settings → Extra message sources**, and in `/admin status`:
- **Embed text:** the title, description, fields and footer of rich embeds. Typical case: an alert an *allowed* monitoring webhook posts only as an embed, which the bot used to see as an empty message. Link previews (third-party page metadata) are never read.
- **Attachment file names:** e.g. *attachment: redis-postmortem.pdf*. Never the files' contents.
- **Forum post tags:** e.g. *forum tags: Bug, Urgent*, read along with the post's messages.
- **Scheduled events:** an event in a voice or stage channel being **created**, **moved** (*moved from 2026-12-24 15:00 UTC to … 17:00 UTC*) or **cancelled** becomes an item for members who follow meetings or events and can see that channel. Each item links to the event, and a move or cancellation is shown in **Follow-ups**. Starting or ending isn't news. **External** events (a place, no channel) are skipped: there's no channel to check who may see them.

Everything read this way is added to the message's text, so it is shown, redacted for AI, kept, purged and permission-checked exactly like message text. Reactions, pins and voice are still not read: reactions are noisy, pin notices are ignored on purpose, and voice would mean processing audio. Owner's choice (2026-12-23): all four sources.

## DEV-28: your own timing controls (2026-12-23)
All of these are the member's explicit choice, per server, and Quiet mode and quiet hours still win.
- **Snooze a rule or kind:** on the web, snooze one of your own rules for 1 hour, 1 day or 1 week, or until you resume it. Own kinds have a **zZ** button that snoozes them for a week. It doesn't match meanwhile, other members are unaffected, and it's listed as *Snoozed until …* with **Resume**.
- **Temporary interests:** **Follow something for a few days**: a topic or keyword for 1–30 days (e.g. `deploy` during a release week). It matches like a watched one, stops by itself, and doesn't change your saved topics and keywords. At most 10 at a time.
- **Rule priority, "only in my digest":** a new rule option, on the web and in Discord's rule form. Its matches go to your digest and never cause a DM by themselves. A critical outage, an always-notify keyword, a notify-now rule or a mention still interrupts. **Why?** says *your rule **X** is set to only in your digest, so it waits for your digest*. So rule priorities are now notify now / treat as important / only in my digest / never.
- **Remind me:** on **Follow-ups**, pick a date and time (in your time zone for that server) for one reminder DM: *⏰ Reminder you asked for · server*, with the message, its facts and a link.
  - Within 30 days, and only for messages you can open.
  - When it's due it's checked again. A deleted, no-longer-visible or now-"cancelled" message cancels it.
  - Quiet hours move it to their end; Quiet mode keeps it in your inbox (no DM).
  - Nothing is reminded unless you ask.
- Per-server digests were already in place (DEV-25: each server's own digest time, optional combining).
- Owner's choices (2026-12-23): all four.

## DEV-29: search and saved items (2026-12-23)
- **Search:** the web's **All servers inbox** has a search box. It searches the text of your own items, case-insensitively, at least 2 characters. It combines with a **Topic** filter (items that matched that topic for you) and the existing server, kind, outcome and time filters.
  - It searches only items you can open now, and only text the bot still keeps (each server sets how long).
  - A deleted message, one you lost access to, or a server you left is never found.
  - Other members' items and channels you can't open are never searched.
- **Saved items:** **☆ Save** on an item, and **Saved only** to list them.
  - Only a reference is stored (server, message, when), never a copy of the text.
  - A saved item stays past the 7-day inbox for as long as its message is kept, and is checked again every time it's shown.
  - It disappears when the message is deleted or you can't open it any more, and is deleted with `/attention forget` and by an hourly clean-up once the message is gone.
  - At most 500 per server.
- Web only, the same page as DEV-25.

## DEV-30: richer meaning matching measured, not adopted (2026-12-23)
A comparison, not a new feature; the bot is unchanged. A frozen synthetic held-out set of messages about a topic **without its words**, plus the 1,000-message corpus for false matches, compared the rules (today), a local fuzzy matcher (no model) and OpenAI embeddings (synthetic text only):

| Holdout (61 synthetic cases) | Rules (today) | Rules + local fuzzy | OpenAI embeddings | Rules + embeddings |
|---|---|---|---|---|
| F1 | 0.226 | 0.395 | **0.690** | 0.650 |
| Recall: same word, other form or typo (15) | 0.267 | 0.933 | 0.933 | 0.933 |
| Recall: other words (30) | 0.100 | 0.100 | **0.867** | 0.867 |
| Unrelated chat matched (of 16) | 1 | 4 | 1 | 2 |
| Corpus messages given a topic their labels lack (of 960) | 305 | 455 | 522 | 661 |

- **Local fuzzy:** finds the same word in other forms and with typos, but wrongly matches unrelated words ("front desk" → frontend, "commute" → community). It adds false matches, so it isn't used.
- **Embeddings:** understand other words far better (recall 0.867 vs 0.100). But they add topics to many more realistic messages, need text sent to OpenAI (the vendor-terms review R7 is still open), and would mean storing vectors or calling for every message. Not adopted now.
- **Recommended next step:** evaluate embeddings only as a *suggestion* source (e.g. proposing words for a member's topic), or with a stricter threshold measured on real (consented) data. Never as a silent extra match.
- **Unchanged:** members' own rules stay in charge; no message embeddings are stored; Jev can't be measured until its key works.
- Owner's choices (2026-12-23): compare local similarity and OpenAI embeddings against a rules baseline; add a winner only if it clearly wins, off by default. None did.

## DEV-31: guided templates and accessibility (2026-12-23)
- **Templates:** *Developer*, *Designer*, *Moderator*, *Founder* and *Student*, in `/attention setup` (a **Start from a template** menu) and in the web onboarding (buttons). Each fills in topics, kinds of message and a delivery mode, for example Developer → api, backend, CI, deploy, kubernetes, postgres, redis, monitoring, security; incidents, security alerts, requests, deadlines, releases; DM right away. Student → events, hackathon, community, meeting; events, deadlines, announcements, meetings; one daily digest.
- **Explicit opt-in:** a template only pre-fills; every choice stays editable, and **nothing is saved until Save and opt in / Opt in**. Opt-in is never inferred, and Cancel leaves you not opted in.
- **Accessibility:**
  - every toggle chip and the Neutral/Watch/Mute buttons say whether they're pressed (`aria-pressed`);
  - the topic buttons are grouped and named after the topic;
  - notices are always in a live region, so screen readers read them;
  - templates have a screen-reader description.
  - Existing labels, focusable native controls and plain error messages are unchanged.
- **Language:** English only (owner's choice, 2026-12-23); localization isn't done.

## Also DM me when I'm @mentioned (2026-12-23)
By default, when someone @mentions a member, Discord pings them and the bot doesn't DM them a second time. Members can now change that per server:
- in `/attention notifications`, the button **Also DM me when I'm @mentioned** / **Don't DM me when Discord pings me**, with a line saying which is on;
- on the web, a switch on the Delivery tab, saved with **Save Schedule**.

When it's on, the bot DMs them too, under their usual settings (Quiet mode, quiet hours, limits). **Why?** for a skipped mention now says where to change it. The default is unchanged.

## Age-restricted channels: excluded unless both the admin and the member opt in (2026-12-23)
Age-restricted (NSFW) channels are now **excluded by default**. Discord's age gate is per person, so two separate opt-ins are needed:
- **Server:** an admin turns on **Age-restricted** (the fifth button in `/admin setup`'s extra-sources row, or the web Server settings). Until then the bot doesn't read those channels at all; nothing is stored.
- **Member:** even then, a member hears about them only after turning on **Include age-restricted channels** for themselves (`/attention notifications` or the web Delivery tab).

Turning either off later cancels any DM still waiting and hides those items from the member's inbox, **Why?**, follow-ups and search. Owner's choice (2026-12-23): admin and each member.
