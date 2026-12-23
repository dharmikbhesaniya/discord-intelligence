# Track A — External Discord Bot: Technical Blueprint

Plan date: 2026-11-27. Status: **plan, not implemented.** Overview and locked decisions: [README](README.md). Prior designs this consolidates: [external-bot](../architecture/external-bot.md), [bot-mvp-delivery](../architecture/bot-mvp-delivery.md), chat4:4033–4934, chat8 (whole).

Working name: **Attention Bot**. Avoid "Discord" in the product name, per Discord's brand guidelines.

> **Policy gate (binding):** explicit preferences only. No inferred profiling of users or relationships, no behavioural learning, and no training on Discord message content. Use synthetic data for evaluation. Re-check permissions at delivery. See [references DIS-09…12](../library/references.md#blocking-policy-gate--external-bot).

## Contents
1. What the bot does (scope)
2. Tech stack
3. Pieces: the 11 modules (and the V2 split into 5 services)
4. Discord setup: intents, permissions, commands
5. Application flows (16 flows)
6. Processing details, stage by stage
7. Data model
8. Contracts (event, decision, model adapter)
9. Validation catalogue (all checks)
10. Near-real-time design
11. Reliability and failure handling
12. Security and privacy
13. Observability
14. Testing and acceptance
15. Repository layout and configuration
16. Build milestones (step by step)
17. Running cost (inputs for the estimate)

---

## 1. Scope

**Problem:** a member of a busy server can't read everything, and Discord's built-in notifications only cover mentions, keywords and whole channels. The bot tells each opted-in member about the messages that matter **to them**, in channels the server allows and the member can see.

**V1 in scope:** server install, admin channel policy, member opt-in, personal Attention Profile (topics, keywords, channels, people the user chooses to follow, event types, delivery mode, quiet hours), default event rules, ingestion, candidate generation, scoring, decision policy, DM notifications, daily digest, `/inbox`, explanations, feedback with suggested setting changes, edit/delete/permission revocation handling, pause/forget, optional model adapter, audit log.

**V1 non-goals:** behavioural learning, cross-server profiles, voice, RAG/knowledge graph, autonomous agents, moderation, web dashboard, Kafka, Kubernetes, vector DB, custom ML training.

---

## 2. Tech stack

| Layer | Choice | Notes |
|---|---|---|
| Language/runtime | **Java 21** (LTS), virtual threads | `spring.threads.virtual.enabled=true` |
| Framework | **Spring Boot 4.x** (pinned: 4.2.0) + **Spring Modulith 2.x** (2.2.0) | module boundaries enforced and tested |
| Discord SDK | **JDA 6.x** (pinned: 6.7.0) | Gateway, sharding, REST, interactions, rate-limit buckets |
| Database | **PostgreSQL 16** | single source of truth: config, journal, decisions, outbox |
| Migrations | **Flyway** | versioned SQL |
| Data access | Spring Data JDBC or JPA (pick one; JDBC recommended for outbox/queue SQL) | `SELECT … FOR UPDATE SKIP LOCKED` for workers |
| Cache | **Caffeine** (in-process) | rule indexes, guild policy, permission snapshots |
| Optional cache | Redis 7 | only if multi-instance coordination is needed (V2) |
| Text matching | Aho-Corasick (e.g. `org.ahocorasick`) + compiled `Pattern` | keyword/topic lexicon in one pass |
| Date/time parsing | Natty or a small custom parser + `java.time` | "tomorrow 10am", deadlines |
| HTTP client | Spring `RestClient`/`WebClient` | for the model adapter |
| Resilience | **Resilience4j** | timeout, circuit breaker, bulkhead, rate limiter |
| Observability | Micrometer → Prometheus + Grafana; OpenTelemetry traces; JSON logs | never log message content |
| Testing | JUnit 5, AssertJ, **Testcontainers** (Postgres), ArchUnit/Modulith tests, k6 or JMH for load | |
| Build | Maven, Docker multi-stage, non-root distroless image | SBOM (CycloneDX) |
| Run | Docker Compose (local/demo); one container + managed Postgres (cloud) | |
| Secrets | env vars from secret store; never in repo | `DISCORD_BOT_TOKEN`, `MODEL_API_KEY`, `DB_*` |

---

## 3. Pieces — the 11 modules

One deployable (`attention-bot`) containing 11 Spring Modulith modules. Modules talk through **interfaces and domain events**, never by reaching into each other's tables.

| # | Module | Responsibility | Owns tables | Main interfaces |
|---|---|---|---|---|
| 1 | `discord-adapter` | JDA setup, gateway listeners, map JDA → internal records, REST send wrapper, interaction routing | — | `DiscordGateway`, `DiscordSender` |
| 2 | `guild` | install/remove, guild policy, channel include/exclude | `guild`, `guild_policy`, `guild_channel_policy` | `GuildPolicyService` |
| 3 | `enrollment` | member opt-in/pause/forget, consent version, delivery settings, quiet hours | `member_enrollment` | `EnrollmentService` |
| 4 | `profile` | Attention Profile: topics, keywords, channels, followed people, event types (explicit only) | `attention_rule` | `ProfileService`, `RuleIndexProvider` |
| 5 | `events` | journal, revisions, edits/deletes, content TTL, clustering | `source_event`, `event_cluster` | `EventJournal`, `ClusterService` |
| 6 | `understanding` | deterministic features + event signals (rules), optional model call | — | `FeatureExtractor`, `SignalService` |
| 7 | `candidates` | compiled rule indexes, candidate retrieval, caps | — | `CandidateEngine` |
| 8 | `authorization` | can user view channel/thread now? permission cache, invalidation on events | — (cache) | `AccessChecker` |
| 9 | `inference` | `DecisionModel` SPI: `RuleOnlyModel`, `JevModel`, `MockModel`; schema validation; timeouts | — | `DecisionModel` |
| 10 | `attention` | scoring, decision table, cooldown, fatigue caps, explanations | `decision` | `AttentionEngine` |
| 11 | `delivery` | outbox, dispatcher, DM/digest/inbox, retries, cancellation, feedback, audit | `delivery_outbox`, `digest_item`, `feedback`, `audit_log` | `DeliveryService`, `FeedbackService` |

Cross-cutting packages (not modules): `common` (ids, clock, errors), `config`, `observability`.

**Name mapping to the earlier ADR** in [bot-mvp-delivery](../architecture/bot-mvp-delivery.md#implementation-modules-and-sequence). Same scope, finer split. Use either set of names, but only one in code.

| This blueprint | bot-mvp-delivery |
|---|---|
| discord-adapter | discord-adapter |
| guild + enrollment | identity-and-consent |
| profile | attention-profile + rules |
| events | events |
| understanding | (part of rules / attention-policy) |
| candidates | candidates |
| authorization | authorization |
| inference | inference-spi |
| attention | attention-policy |
| delivery | delivery |
| `observability` package | observability |

### 3.1 Dependency direction (no cycles)

```mermaid
flowchart TD
 DA[discord-adapter] --> GU[guild]
 DA --> EN[enrollment]
 DA --> PR[profile]
 DA --> EV[events]
 DA --> DE[delivery]
 EV --> UN[understanding]
 UN --> IN[inference]
 UN --> CA[candidates]
 CA --> PR
 CA --> AU[authorization]
 CA --> EN
 CA --> AT[attention]
 AT --> DE
 DE --> AU
 GU --> AU
```

### 3.2 V2 scale-out (only when metrics demand it)

| V2 service | Modules inside | Split trigger |
|---|---|---|
| `gateway-ingestor` (one per shard group) | discord-adapter (gateway part), events (journal write) | > ~2,000 guilds or gateway CPU > 60 % |
| `intelligence-worker` (N replicas) | understanding, candidates, authorization, inference, attention | p95 decision latency over budget at peak |
| `delivery-dispatcher` | delivery (send part) | REST backlog, rate-limit contention |
| `interaction-api` | discord-adapter (interactions), guild, enrollment, profile | command latency affected by ingestion load |
| `scheduler` | digest, expiry, purge, reconciliation jobs | job runtime interferes with hot path |
| + Kafka/Redpanda | topics `source-events` (key `channel_id`), `decisions` (key `user_id`), `deliveries` | replaces the Postgres journal as the hand-off |

---

## 4. Discord setup

### 4.1 Gateway intents

| Intent | Needed for | Privileged |
|---|---|---|
| `GUILDS` | guilds, channels, roles, threads, permission overwrites | no |
| `GUILD_MESSAGES` | message create/update/delete in guilds | no |
| `MESSAGE_CONTENT` | reading message text (otherwise empty except mentions/DMs to bot) | **yes** — toggle in portal while under 10,000 users who can see the app (since 10 June 2026; was 100 servers); review needed after that, renewed yearly (verify DIS-10/11) |
| `GUILD_MEMBERS` | member role changes, leaves → permission invalidation; member cache for opted-in users | **yes** |
| `GUILD_SCHEDULED_EVENTS` (JDA `SCHEDULED_EVENTS`, DEV-27) | scheduled event create/update/delete; used only where an admin turned **Scheduled events** on; cache flag `SCHEDULED_EVENTS` for update events | no |

**Not requested:** `GUILD_PRESENCES` (not needed), `DIRECT_MESSAGES` content, voice.

JDA config: `MemberCachePolicy` = **only opted-in members** (custom policy backed by the enrollment set). Chunking is off; cache flags limited to what is needed. This keeps memory small and avoids holding data on non-participants.

### 4.2 Bot permissions (install URL)

`View Channels` and `Read Message History` (needed for thread context and the F15 reconciliation). Nothing else. DMs, embeds and buttons in DMs don't need guild permissions. Slash commands come from the `applications.commands` scope, not a bot permission. **No** Administrator, Manage, Send Messages or Mention Everyone. If a future feature posts in a server channel, add `Send Messages` + `Embed Links` then.

### 4.3 Commands and components

| Command | Who | What |
|---|---|---|
| `/admin setup` | Manage Server | enable bot, choose included channels, exclude private by default, allow DMs, allow model inference, retention days |
| `/admin channels` | Manage Server | *merged into `/admin setup` in M2* (the channel picker is part of the setup message) |
| `/admin status` | Manage Server | health, opted-in count (number only), last event time, model on/off |
| `/attention setup` | any member | 3-step ephemeral onboarding: topics → event types → delivery mode |
| `/attention topics` / `keywords` / `channels` / `people` / `events` | member | edit explicit preferences (select menus, modals) |
| `/attention notifications` | member | Immediate / Important only / Digest only / Quiet; digest time; quiet hours; hourly cap |
| `/attention pause` / `resume` | member | stop/restart processing for this user |
| `/attention forget` | member | delete all their data in this guild |
| `/attention why <id>` | member | full explanation of a decision |
| `/inbox` | member | ephemeral list of INBOX/DIGEST items (re-checks access per item) |
| Message context menu **"Track this"** | member | follow a thread/topic from a message |
| Buttons on DMs | member | `[Open message] [Useful] [Not useful] [Why?] [Mute this topic]` |

Custom-id format: `att:{action}:{decisionId}:{sig}`. `sig` is a truncated HMAC of the action, decisionId and userId, so forged or replayed ids are rejected. Discord caps a custom id at 100 characters, so use a base64url-encoded UUID and 16-byte HMAC.

**Mapping to the command names in [external-bot B02](../architecture/external-bot.md#b02--installation-and-individual-enrollment):** `/setup` → `/attention setup`, `/rules` and `/preferences` → `/attention topics|keywords|channels|people|events|notifications`, `/digest` → `/attention notifications` + `/inbox`, `/pause` → `/attention pause`, `/forget` → `/attention forget`. One root command (`/attention`) keeps everything in one place in Discord's command picker.

Discord UI limits to design around: a select menu has ≤ 25 options, a message has ≤ 5 action rows, a modal has ≤ 5 inputs. Long lists (channels, topics) are paged, or chosen by category.

---

## 5. Application flows

### F1 — Install
1. Admin opens the install URL (scopes `bot applications.commands`, permissions from §4.2).
2. `GuildJoinEvent` → `guild` row `ACTIVE`, default `guild_policy` (intelligence **off** until setup; private channels excluded).
3. Register guild commands (or global once stable).
4. Send no message on install: there is no interaction to reply to, and the bot has no Send Messages permission. The install guide and the bot's profile description tell the admin to run `/admin setup`. Never DM members.

### F2 — Admin setup
1. `/admin setup` → check `MANAGE_SERVER` (V-CFG-01) → deferred ephemeral reply (3 s ack rule).
2. Show a channel multi-select (text, announcement and forum channels the **bot** can view), with toggles for DMs, model, and retention.
3. Validate (V-CFG-02..06) → save with `version+1` → audit log → rebuild the guild's caches → reply with a summary.

### F3 — Member opt-in (`/attention setup`)
```mermaid
sequenceDiagram
 actor M as Member
 participant D as Discord
 participant B as Bot
 participant DB as Postgres
 M->>D: /attention setup
 D->>B: SlashCommandInteraction
 B->>B: V-ENR-01 guild enabled? V-ENR-02 not a bot
 B-->>D: deferReply(ephemeral)
 B->>M: Step 1 topics select (max 25 options)
 M->>B: selection
 B->>M: Step 2 event types
 M->>B: selection
 B->>M: Step 3 delivery mode + consent text
 M->>B: Confirm
 B->>DB: upsert member_enrollment(OPTED_IN, consent_version) + attention_rule rows
 B->>B: add user to member cache policy, invalidate rule index(guild)
 B->>M: "You're set. Change any time with /attention."
 B->>D: test DM (detect DMs blocked → V-DLV-04)
```

### F4 — Message → notification (main hot path)
```mermaid
sequenceDiagram
 participant G as Discord Gateway
 participant A as discord-adapter
 participant J as events (journal)
 participant U as understanding
 participant C as candidates
 participant Z as authorization
 participant T as attention
 participant O as delivery (outbox)
 participant R as Discord REST
 G->>A: MESSAGE_CREATE
 A->>A: V-ING-01..06 (bot? system? guild active? channel included?)
 A->>J: insert source_event (idempotent on message_id+rev)
 J-->>U: in-process event (priority lane)
 U->>U: features + EventSignals (rules) [+ model if enabled & needed]
 U->>J: attach to cluster
 U->>C: candidates(event, signals)
 C->>Z: filter canView(user, channel/thread) + opted-in
 Z-->>C: eligible users
 C->>T: score each eligible user
 T->>T: decision table, cooldown, cap, quiet hours
 T->>O: insert decision + outbox rows (same transaction)
 O->>Z: re-check access (auth #2)
 O->>R: send DM with buttons
 R-->>O: 200 / 429 / 50007
 O->>O: mark SENT / retry / fallback to inbox
```

### F5 — Message edited
1. `MessageUpdateEvent` → new revision `rev+1` (revision fence: ignore any older revision).
2. If the content hash is unchanged (embed-only update), stop.
3. Re-run understanding → if the decision changes for a user:
   - pending (not sent) → cancel and replace.
   - already sent + material change (time/date/status/severity changed) → send one "Updated:" follow-up, threaded to the original DM, respecting caps.
   - otherwise → update the inbox item only.

### F6 — Message deleted
`MessageDeleteEvent` / bulk delete → mark `DELETED`, purge stored content immediately, cancel all pending outbox rows, remove inbox/digest items. Sent DMs can't be recalled; DMs carry only a short preview and a link, so the link now resolves to nothing.

### F7 — Permission change (revocation)
Triggers: `GuildMemberRoleRemove/Add`, `RoleUpdatePermissions`, `PermissionOverrideCreate/Update/Delete`, `ChannelDelete`, `ThreadMemberLeave`/private thread changes, `GuildMemberRemove`, guild `ChannelUpdate` (moved category → overwrites change).
1. Invalidate affected permission-cache keys (user × guild, or channel × all).
2. Find pending outbox, digest and inbox items for the affected scope → re-check each → cancel where access is now denied.
3. A member leaving the guild → enrollment set to `LEFT` and the user's pending items cancelled (data kept per retention unless they rejoin, or purged on `/forget`).

### F8 — Feedback
1. Button `Useful` / `Not useful` → verify HMAC + owner (V-FB-01..03) → store `feedback`.
2. `Not useful` → ephemeral reason select: *Not relevant · Too frequent · Already knew · Wrong topic · Not important*.
3. The reason produces a **suggestion** with buttons, never an automatic change. For example: "Mute topic `kubernetes`?" `[Apply] [No]`, "Move #general to Digest?", or "Lower hourly cap to 4?"
4. `[Apply]` → creates or edits an explicit rule (version+1, audit). Threshold tuning uses only **aggregate counts** (verdicts per event type, reason and outcome) and the synthetic labeled set. Individual feedback rows are deleted with the user's other data and are never used to train models or to infer interests.

### F9 — Digest
Scheduler every minute: users whose `digest_time` (in their timezone) is due → collect `digest_item`s → **re-check access per item** → group by event type and cluster → one DM (embed pages if long) → mark items sent. Nothing due → no DM.

### F10 — Inbox (`/inbox`)
Ephemeral, paginated list of the last 7 days of INBOX + DIGEST items. Each item's access is re-checked on render; denied items are hidden silently.

### F11 — Quiet hours / pause
Decision step 8 converts `IMMEDIATE` → `DIGEST` inside quiet hours, unless the event is critical. `/attention pause` → enrollment `PAUSED`: the user drops out of candidate generation immediately (cache invalidation).

### F12 — Forget / opt-out
`/attention forget` → confirm button → delete the user's enrollment, rules, decisions, outbox, feedback and digest items for that guild → audit the deletion (actor + count only) → evict from the member cache.

### F13 — Bot removed from guild
`GuildLeaveEvent` → guild `REMOVED`, stop ingestion, cancel all pending deliveries, schedule a purge of all guild data after `retention_days` (default 0 = immediate) per Discord policy.

### F14 — Model outage
Circuit breaker opens (error rate > 50 % over 20 calls, or p95 > timeout) → `inference` returns `RuleOnly` signals with `model_version="rules"` → decisions continue. Reasons show "rule-based". A half-open probe every 30 s restores the model. No event waits on the model longer than 800 ms.

### F15 — Gateway disconnect / downtime
JDA resumes sessions and replays events missed during short disconnects. After longer downtime, events are **not** replayed by the gateway. A reconciliation job then fetches channel history (`Get Channel Messages`, 100 per request, rate-limited) only for included channels and only back to the last journaled message, capped at 1 h. These are marked `backfill` and never sent as `IMMEDIATE` if older than 15 min (they go to `DIGEST`).

### F16 — Limited-capability mode (no Message Content intent)
If the `MESSAGE_CONTENT` intent is not granted (not approved, or turned off), content arrives empty, except in messages that mention the bot. The bot detects this at startup and through V-ING-10, and switches the guild to limited mode instead of producing wrong results:
- Candidates and signals come only from metadata: user/role mentions, replies, thread activity, channel level, attachments, author follows.
- Members can still share content on purpose: the **"Track this"** message command, and mentioning the bot in a message (for example `@Attention announce …`), both give the bot that message's content.
- `/admin status` and `/attention setup` say clearly that the server is in limited mode.
- The demo can run in either mode. Limited mode shows that the design works without broad content access ([bot-mvp-delivery](../architecture/bot-mvp-delivery.md#mvp-scope-and-user-flow), step 3).

---

## 6. Processing details, stage by stage

### 6.1 Ingestion (discord-adapter → events)
- Never do work on JDA's event thread: validate (V-ING), journal-insert (≈1–5 ms), hand off to a bounded virtual-thread executor per **priority lane**.
- Map to `SourceEvent` (§8.1). Keep `content` only if the guild has at least one opted-in member and the channel is included. Encrypt it (AES-GCM, key from env) with a TTL of 24 h (configurable 0–72 h), used only for context, clustering and the preview.
- Idempotency: unique `(message_id, revision)`.

### 6.2 Feature extraction (deterministic, < 2 ms)
`mentions_user_ids[]`, `mentions_role_ids[]`, `mentions_everyone`, `is_reply`, `reply_to_author`, `in_thread`, `thread_id`, `has_link`, `link_domains[]`, `has_attachment`, `has_code_block`, `has_question`, `time_expressions[]` (parsed to instants in the server's or user's timezone), `urgency_terms[]` (down, outage, urgent, asap, blocker, sev1, CVE-, rollback, broken prod…), `request_patterns[]` ("can you", "please review", "assigned to", "@x take"), `announcement_channel`, `author_has_role_ids[]` (roles only, no profiling), `length`, `language` (cheap detector).

### 6.3 Event understanding (once per event)
- Rule classifier: weighted lexicon + patterns per event type → `event_type`, `topics[]` (matched against the guild topic dictionary, built from all users' declared topics plus defaults), `urgency`, `actionability`, `confidence`.
- **Model call only if** the model is enabled for the guild **and** (≥ 1 candidate exists) **and** (rule confidence < 0.7, or the event type is ambiguous). This keeps model calls to a small fraction of messages.
- Model input is minimal: message text (truncated to 1,000 characters), channel name, up to 3 previous messages from the same thread (truncated), and the list of candidate topics. **No user identities.**

### 6.4 Conversation grouping
Cluster key = `channel_id` + `thread_id` + `event_type` + topic set. Window: 10 min sliding (incident: 60 min). Fingerprint = `sha256(guild, channel, thread, event_type, sorted(topics))`. Cluster states: `OPEN → ESCALATED → RESOLVED → CLOSED` ("fixed", "resolved" or "rolled back" terms → RESOLVED). A new message in an open cluster updates the cluster. Users get a new push only on **escalation** (urgency up by ≥ 0.2, or the type becomes INCIDENT or SECURITY_ALERT) or **resolution** (only if they were notified of the start).

### 6.5 Candidate generation
Per-guild **compiled rule index** (rebuilt on rule version change, cached in Caffeine):
- `keywordAutomaton` (Aho-Corasick over all users' keywords/topics → user ids)
- `channelIndex[channel_id] → {user: level HIGH/MEDIUM/LOW/IGNORE}`
- `personIndex[author_id] → users who chose to follow that author` (explicit)
- `eventTypeIndex[type] → users`
- `roleMentionIndex[role_id] → opted-in users with role` (from member cache)
- `alwaysRules`, `neverRules` per user

Candidates = ∪ of hits + directly mentioned opted-in users (for the duplicate-ping check) + users with channel `HIGH`. Then remove users with channel `IGNORE` or a matching `NEVER` (cheap early exit). Ordered by explicit strength. **DEV-19:** up to **1000 candidates per event** are decided normally, in batches of **200**; the DMs of batch k (k = 0, 1, …) wait k minutes, so one message never sends hundreds of DMs at once. Beyond 1000 they get `INBOX` only. Metrics: `attention.candidates.deferred` (DMs queued in a later batch) and `attention.candidates.overflow` (inbox only).

### 6.6 Eligibility (auth #1)
For each candidate: `enrollment == OPTED_IN` and `member != null` and `member.hasAccess(channel)` (thread: parent access + private-thread membership) and the bot itself can still view the channel. Cache `(guild, user, channel) → bool` for 5 min, invalidated by F7 events. Unknown → **deny**.

### 6.7 Personal scoring
- `R` = `max(topicMatch, channelLevel)`, where `topicMatch` = max over matched explicit interests of (topic weight × match strength) and `channelLevel` = HIGH 0.8 / MEDIUM 0.5 / LOW 0.2 / unset 0. The result stays in [0,1]. The model is used for relevance only if it's enabled and the case is ambiguous.
- `X` from explicit preferences (ALWAYS 1.0; BOOST 0.6–0.9; follows author 0.7; event type selected in profile 0.6; channel marked important 0.6).
- M8 refinements (measured on the corpus, finding P49–P50): a critical incident/security alert in an event type the member follows gets `R ≥ 0.8`; a request or task that @mentions other people caps a bystander's `A` at 0.3.
- Compute `score` and apply the decision table ([README §4](README.md#4-canonical-scoring-spec-policy_version--1)). Produce `reason_codes` such as `TOPIC_MATCH:redis`, `CHANNEL_HIGH:#incidents`, `URGENCY_HIGH`, `FOLLOWS_AUTHOR`, `QUIET_HOURS_DEFERRED`, `COOLDOWN_MERGED`.

### 6.8 Decision → outbox (one transaction)
Insert `decision` (unique `event_id, revision, user_id`) and, if IMMEDIATE, `delivery_outbox` with `idempotency_key = sha256(event_id|revision|user_id|channel)`. If DIGEST, insert `digest_item`. Then `NOTIFY outbox_wakeup` (Postgres LISTEN/NOTIFY) so the dispatcher sends at once, with no polling delay.

### 6.9 Dispatcher
- Workers claim rows with `FOR UPDATE SKIP LOCKED` ordered by `priority, created_at`.
- Auth #2 → build the message: title, one-line summary (template or truncated text ≤ 200 characters), channel, "Why you're seeing this" (top 2 reasons), jump link, buttons.
- Send via `user.openPrivateChannel().flatMap(ch -> ch.sendMessage(...))`. JDA handles per-route rate limits; we add a global token bucket at 30 req/s (below Discord's 50/s) and per-user ≤ 1 DM/5 s. When a member's slot opens, their other queued DMs in the same server (≤ 5) go out in the same DM as "Also urgent" lines, each re-checked at send time (P59).
- Result handling: 200 → `SENT` (store DM message id); 429 → retry after the given delay; 50007 (DMs closed) → `FAILED_DM_CLOSED`, set `enrollment.dm_available=false`, item to inbox, tell the user on their next interaction; 5xx/timeout → exponential backoff with jitter (1 s, 4 s, 15 s, 60 s, max 5) → `DEAD` + alert.

### 6.10 Feedback & tuning
Weekly offline job (or manual): compute precision, urgent recall and notification rate per event type from feedback and the labeled synthetic set → propose a new `policy_version` (thresholds/weights). Activate it by config, never automatically.

---

## 7. Data model (PostgreSQL)

```sql
guild(guild_id bigint pk, name text, status text check (status in ('ACTIVE','REMOVED')),
      installed_at timestamptz, removed_at timestamptz)

guild_policy(guild_id bigint pk references guild, intelligence_enabled bool default false,
      allow_dm bool default true, allow_model bool default false, exclude_private bool default true,
      content_ttl_hours int default 24 check (content_ttl_hours between 0 and 72),
      retention_days int default 30, version int, updated_by bigint, updated_at timestamptz)

guild_channel_policy(guild_id bigint, channel_id bigint, mode text check (mode in ('INCLUDE','EXCLUDE')),
      primary key (guild_id, channel_id))

member_enrollment(guild_id bigint, user_id bigint, status text check (status in ('OPTED_IN','PAUSED','LEFT')),
      consent_version int, delivery_mode text, digest_time time, timezone text,
      quiet_start time, quiet_end time, max_immediate_per_hour int default 6,
      skip_native_pings bool default true, dm_available bool default true,
      enrolled_at timestamptz, updated_at timestamptz, primary key (guild_id, user_id))

attention_rule(rule_id uuid pk, guild_id bigint, user_id bigint null /* null = server default */,
      kind text /* TOPIC KEYWORD CHANNEL PERSON EVENT_TYPE ROLE_MENTION REGEX COMPOSITE */,
      condition jsonb, action text /* ALWAYS BOOST MUTE NEVER */, weight numeric(3,2),
      priority int, enabled bool, version int, source text default 'EXPLICIT',
      created_at timestamptz, updated_at timestamptz)
  index (guild_id, enabled)

source_event(event_id uuid pk, guild_id bigint, channel_id bigint, thread_id bigint null,
      message_id bigint, revision int, author_id bigint, created_at timestamptz, received_at timestamptz,
      status text /* ACTIVE EDITED DELETED */, origin text /* LIVE BACKFILL */,
      content_enc bytea null, content_hash bytea, content_expires_at timestamptz,
      features jsonb, signals jsonb, cluster_id uuid null,
      unique (message_id, revision))
  index (channel_id, created_at)

event_cluster(cluster_id uuid pk, guild_id bigint, channel_id bigint, thread_id bigint null,
      fingerprint bytea, event_type text, state text, max_urgency numeric(3,2),
      first_seen timestamptz, last_seen timestamptz)
  index (fingerprint, last_seen)

decision(decision_id uuid pk, event_id uuid, revision int, user_id bigint, guild_id bigint,
      outcome text /* IMMEDIATE DIGEST INBOX SUPPRESS */, score numeric(4,3), components jsonb,
      reason_codes text[], policy_version int, rule_versions jsonb, model_version text,
      created_at timestamptz, unique (event_id, revision, user_id))

delivery_outbox(delivery_id uuid pk, decision_id uuid, user_id bigint, kind text /* DM UPDATE */,
      priority smallint, status text /* PENDING SENDING SENT CANCELLED FAILED_DM_CLOSED DEAD */,
      idempotency_key bytea unique, attempts int, next_attempt_at timestamptz,
      discord_message_id bigint null, last_error text, created_at timestamptz, sent_at timestamptz)
  index (status, priority, next_attempt_at)

digest_item(decision_id uuid pk, user_id bigint, guild_id bigint, due_at timestamptz, sent_at timestamptz null)
inbox view = decision where outcome in ('INBOX','DIGEST') and created_at > now() - 7 days

feedback(feedback_id uuid pk, decision_id uuid, user_id bigint, verdict text, reason text,
      suggestion text null, suggestion_applied bool, created_at timestamptz)

audit_log(id bigserial pk, guild_id bigint, actor_id bigint, action text, details jsonb, at timestamptz)

dead_letter(id bigserial pk, stage text, event_id uuid null, delivery_id uuid null,
      error_code text, error_detail text /* no message content */, attempts int,
      first_failed_at timestamptz, last_failed_at timestamptz, resolved bool default false)
```

Retention jobs (hourly): null `content_enc` after `content_expires_at`; delete `source_event` / `decision` / `delivery_outbox` older than `retention_days`; delete everything for `REMOVED` guilds after their retention.

---

## 8. Contracts

### 8.1 `SourceEvent` (internal, also the V2 Kafka payload)
```json
{ "schema": "source-event/1", "event_id": "uuid", "guild_id": "…", "channel_id": "…", "thread_id": null,
  "message_id": "…", "revision": 1, "author_id": "…", "author_is_bot": false,
  "created_at": "2026-11-27T10:00:00Z", "origin": "LIVE",
  "content": "<encrypted at rest, TTL>", "reply_to_message_id": null,
  "mentions": {"users": [], "roles": [], "everyone": false}, "attachments": 0, "embeds": 0 }
```

### 8.2 `EventSignals`
```json
{ "schema": "event-signals/1", "event_id": "uuid", "revision": 1, "event_type": "INCIDENT",
  "topics": ["redis","production"], "urgency": 0.92, "actionability": 0.40, "significance": 0.90,
  "confidence": 0.81, "source": "rules|model:jev-x.y", "time_expressions": [] }
```

### 8.3 `Decision`
```json
{ "schema": "decision/1", "decision_id": "uuid", "event_id": "uuid", "revision": 1, "user_id": "…",
  "outcome": "IMMEDIATE", "score": 0.91,
  "components": {"R": 0.95, "U": 0.92, "A": 0.40, "X": 0.80, "C": 0.81},
  "reason_codes": ["TOPIC_MATCH:redis", "CHANNEL_HIGH:#incidents", "URGENCY_HIGH"],
  "policy_version": 1, "model_version": "rules" }
```

### 8.4 `DecisionModel` SPI (provider-neutral)
```java
public interface DecisionModel {
  String version();
  ModelSignals evaluate(ModelRequest request, Duration timeout);   // throws ModelUnavailable
}
record ModelRequest(String eventId, String text, String channelName, List<String> context,
                    List<String> candidateTopics, Set<String> allowedEventTypes) {}
record ModelSignals(String eventType, Map<String, Double> topicScores, double urgency,
                    double actionability, double confidence) {}
```
Implementations: `RuleOnlyModel` (default), `JevModel` (HTTP, bearer key, endpoint configurable; **verify the API before use**), `MockModel` (tests). The output is validated by V-AI checks before use.

Golden test vectors: `contracts/golden/*.json` (input event → expected signals and per-persona decisions). The Rust challenger and the native proposal reuse these.

---

## 9. Validation catalogue (all checks)

Every check has an ID, used in code (`ValidationCode` enum), metrics and logs.

### 9.1 Ingestion — V-ING
| ID | Check | On failure |
|---|---|---|
| V-ING-01 | Author is not a bot/webhook (configurable allow for specific webhooks, e.g. CI alerts) | drop |
| V-ING-02 | Message type is default/reply/thread-starter (not join, pin or boost system messages) | drop |
| V-ING-03 | Guild status ACTIVE and `intelligence_enabled` | drop |
| V-ING-04 | Channel/thread effectively INCLUDED (thread inherits parent). *Selected* mode: only channels the admin picked (private ones only if picked). *All channels* mode (P60): every channel except the skip list; private channels (@everyone can't see them) only when the admin turns off "skip private channels"; unknown privacy counts as private | drop |
| V-ING-05 | Bot can view the channel (the event can arrive just after a permission loss) | drop |
| V-ING-06 | Guild has ≥ 1 opted-in member (else don't store content) | journal metadata only |
| V-ING-07 | `(message_id, revision)` not already journaled | skip (idempotent) |
| V-ING-08 | Revision ≥ the latest known revision | skip stale |
| V-ING-09 | Content length ≤ 4,000 characters; strip zero-width/control characters; normalize Unicode NFKC | truncate/normalize |
| V-ING-10 | `MESSAGE_CONTENT` present (empty content plus non-empty attachments/embeds is normal; empty everything = intent missing) | metric + admin `/status` warning |
| V-ING-11 | Event age ≤ 15 min for `LIVE` (otherwise treat as `BACKFILL`) | downgrade to non-immediate |

### 9.2 Configuration — V-CFG
| ID | Check | On failure |
|---|---|---|
| V-CFG-01 | Admin commands require `MANAGE_SERVER` (checked live, not only via command default permissions) | ephemeral error |
| V-CFG-02 | Channel ids belong to this guild and are a supported type: text, announcement, forum, media, or their threads. Voice, stage and category channels are not sources (a category can be chosen as a shortcut for its children) | reject item |
| V-CFG-03 | Retention 0–365, content TTL 0–72 h, hourly cap 1–30, valid IANA timezone, quiet hours parse | reject with message |
| V-CFG-04 | Optimistic lock: submitted `version` == current | "settings changed, reopen" |
| V-CFG-05 | Enabling the model requires the admin to accept the data-transfer notice | block until accepted |
| V-CFG-06 | Every change writes an `audit_log` row | transaction fails if not |

### 9.3 Enrollment & profile — V-ENR / V-RULE
| ID | Check | On failure |
|---|---|---|
| V-ENR-01 | Guild enabled before opt-in | explain, ask admin |
| V-ENR-02 | User is a human member of the guild | reject |
| V-ENR-03 | Current consent version accepted (re-prompt if the version increases) | user excluded until accepted |
| V-RULE-01 | Item limits per member per server: ≤ 25 watched + ≤ 25 muted topics, ≤ 100 watched + ≤ 100 always keywords (2–64 characters each), ≤ 25 important + ≤ 25 ignored channels. Stored as one rule row per (kind, action) holding a list, so a whole profile is ≤ 7 rows (changed in M2 from "max 50 rules", which conflicted with 100 keywords) | reject |
| V-RULE-02 | Regex: allowed only in server defaults (admin), compiled with a timeout-safe engine (RE2J); per-user regex disabled | reject |
| V-RULE-03 | PERSON rules may reference only guild members. They're stored as an explicit follow set by the user, never inferred or shown to the followed person, and dropped if the guild policy disables person rules (default on, but listed for Discord policy review, since "relationship" data is a sensitive area under DIS-09) | reject unknown |
| V-RULE-04 | CHANNEL rules only for channels the user can currently see | reject |
| V-RULE-05 | Conflicting ALWAYS + NEVER on the same condition → NEVER wins; warn the user | warn |
| V-RULE-06 | Composite rule depth ≤ 3, ≤ 10 conditions. Implemented as flat member rules (P62): every set part must match (≤ 10 phrases with any/all, topics, kinds, ≤ 10 channels the member can see), at least one condition, ≤ 20 rules per member | reject |
| V-RULE-07 | A rule change bumps the version and invalidates the guild index within ≤ 1 s | — |

### 9.4 Understanding & model — V-AI
| ID | Check | On failure |
|---|---|---|
| V-AI-01 | Model allowed for this guild (`allow_model`) and the breaker is closed | rules-only |
| V-AI-02 | Request contains no user ids, names or roles; text truncated; secrets redacted (tokens, keys, emails via regex) | redact |
| V-AI-03 | Response matches the JSON schema; `event_type` in the allowed enum; all scores in [0,1]; topics ⊆ candidate topics | discard → rules-only |
| V-AI-04 | Timeout 800 ms; ≤ 1 retry for idempotent calls only if time budget remains | rules-only |
| V-AI-05 | Prompt-injection guard: message text is passed as data and never as instructions. Any "instructions" in the output are ignored; the model can't trigger actions | — |
| V-AI-06 | Large disagreement between model and rules (e.g. rules INCIDENT 0.9, model SOCIAL) → keep the higher-severity type, lower confidence | flag metric |
| V-AI-07 | Per-guild model budget (calls/min) | rules-only beyond the budget |

### 9.5 Candidates & authorization — V-AUTH
| ID | Check | On failure |
|---|---|---|
| V-AUTH-01 | Candidate is OPTED_IN (not PAUSED/LEFT) | remove |
| V-AUTH-02 | `member.hasAccess(channel)` true now (role + overwrites + timeout state). Only exception (P64): an admin shared the channel's urgent alerts with one of the member's roles → summary-only DM (no text, no link), never inbox/digest, re-checked at send | remove |
| V-AUTH-03 | Thread: parent access, and membership if it's a private thread | remove |
| V-AUTH-04 | Unknown member/cache miss → fetch member (rate-limited) or **deny** | deny |
| V-AUTH-05 | Author ≠ candidate (no notifying people of their own messages) | remove |
| V-AUTH-06 | Candidates decided ≤ 1000, in batches of 200, a minute apart (DEV-19) | beyond 1000 → INBOX |
| V-AUTH-07 | Auth #2 at dispatch: re-run 01–04; permission epoch unchanged or re-checked | cancel |
| V-AUTH-08 | Auth #3 at read: `/inbox`, digest build, `[Open]` and `[Why?]` re-check | hide |

### 9.6 Decision — V-DEC
| ID | Check | On failure |
|---|---|---|
| V-DEC-01 | Exactly one decision per `(event, revision, user)` (unique key) | skip |
| V-DEC-02 | Score in [0,1]; components present; `policy_version` is active | fail → SUPPRESS + alert |
| V-DEC-03 | NEVER rule beats everything; ALWAYS beats thresholds | — |
| V-DEC-04 | Native ping duplicate (user directly @mentioned + `skip_native_pings`) | SUPPRESS |
| V-DEC-05 | Cooldown per (user, cluster) 15 min; per (user, topic) 15 min | merge/DIGEST |
| V-DEC-06 | Hourly immediate cap | DIGEST |
| V-DEC-07 | Quiet hours, except critical | DIGEST |
| V-DEC-08 | Confidence < 0.70 cannot be IMMEDIATE | DIGEST |
| V-DEC-09 | Backfill/old events cannot be IMMEDIATE | DIGEST |
| V-DEC-10 | Event or cluster already RESOLVED before dispatch → don't send the "start" notification | SUPPRESS |

### 9.7 Delivery — V-DLV
| ID | Check | On failure |
|---|---|---|
| V-DLV-01 | Idempotency key unique (no double send across retries/restarts) | skip |
| V-DLV-02 | Source event still ACTIVE (not deleted); revision is the latest | cancel |
| V-DLV-03 | `allow_dm` for the guild and `dm_available` for the user | INBOX |
| V-DLV-04 | 50007 Cannot send to user → mark DMs closed | INBOX + tell the user later |
| V-DLV-05 | Preview ≤ 200 characters, mentions neutralized (`allowedMentions` none), no attachments forwarded | — |
| V-DLV-06 | Global token bucket and per-user rate | delay |
| V-DLV-07 | Max 5 attempts with backoff + jitter | DEAD + alert |
| V-DLV-08 | Button custom-id HMAC valid and clicker == recipient | reject |

### 9.8 Feedback — V-FB
| ID | Check | On failure |
|---|---|---|
| V-FB-01 | HMAC valid, decision exists, clicker owns it | reject |
| V-FB-02 | One verdict per decision (latest wins) | overwrite |
| V-FB-03 | Suggestions apply only on an explicit `[Apply]` click | — |
| V-FB-04 | Feedback rate limit 30/min/user | ignore extra |

### 9.9 Interactions — V-INT
| ID | Check | On failure |
|---|---|---|
| V-INT-01 | Every interaction is acknowledged within 3 s (`deferReply`/`deferEdit` first for anything that touches the DB) | Discord shows "interaction failed"; metric |
| V-INT-02 | Follow-ups only within the 15-minute interaction token lifetime; after that, send a new ephemeral prompt | restart the flow |
| V-INT-03 | Setup flows carry state in the custom id (step + nonce) and expire after 10 min | "this menu expired, run the command again" |
| V-INT-04 | All configuration replies are ephemeral; no user setting is ever visible to others | — |
| V-INT-05 | Modal/free-text input is length-limited, trimmed and validated with the same V-RULE checks | reject with a message |

### 9.10 Privacy & ops — V-PRIV / V-OPS
| ID | Check |
|---|---|
| V-PRIV-01 | No message content in logs, metrics labels or traces (only ids + hashes) |
| V-PRIV-02 | Content encrypted at rest and deleted at TTL; verified by a daily job + metric |
| V-PRIV-03 | `/attention forget` and guild removal purge are complete (integration test counts rows = 0) |
| V-PRIV-04 | Data of non-opted-in members is never stored beyond author id on an event |
| V-OPS-01 | Startup fails fast if required intents/permissions are missing or migrations are pending |
| V-OPS-02 | Health endpoints: liveness, readiness (DB + gateway connected + shards ready) |
| V-OPS-03 | Config schema validated at boot (`@Validated @ConfigurationProperties`) |

---

## 10. Near-real-time design

### 10.1 Latency budget for an `IMMEDIATE` (p95 test targets)

| Step | Budget | Technique |
|---|---:|---|
| Discord → bot gateway | (Discord-controlled) | — |
| Validate + journal insert | 10 ms | single INSERT, prepared statement, HikariCP pool |
| Hand-off to worker | < 1 ms | in-memory bounded queue, virtual threads |
| Features + rule signals | 5 ms | precompiled Aho-Corasick and patterns |
| Optional model | ≤ 800 ms (hard) | only ambiguous cases; breaker; else 0 ms |
| Candidates + auth #1 | 10 ms | Caffeine indexes + permission cache |
| Scoring + decision + outbox tx | 15 ms | one transaction, batch insert |
| Outbox wake-up | < 5 ms | Postgres `LISTEN/NOTIFY`, plus a 1 s safety poll |
| Auth #2 + send DM | 150–400 ms | JDA REST; DM channel id cached per user |
| **Total (rule-only)** | **≈ 0.2–0.5 s** | |
| **Total (with model)** | **≤ 1.5 s** | |

### 10.2 Priority lanes and backpressure

| Lane | What | Executor | When saturated |
|---|---|---|---|
| P0 | events with urgency ≥ 0.8 or an ALWAYS hit, deliveries for IMMEDIATE | dedicated, never shed | — |
| P1 | normal events with ≥ 1 candidate | shared pool | skip model (rules-only) |
| P2 | edits, events with 0 candidates, digest building | shared pool | delay |
| P3 | backfill, retention, reconciliation | single thread | pause |

The lane is picked right after the journal insert, from cheap facts available without any model: urgency-lexicon hit, a channel any opted-in user marked HIGH, an ALWAYS keyword hit in the Aho-Corasick pass, or a direct mention of an opted-in user → P0; else P1 if the guild has opted-in users; edits → P2. Deliveries inherit the lane of their decision. Queues are bounded (e.g. 10k events). When full, the journal still records the event and a catch-up worker processes it later as `DIGEST` only. The bot never drops a journaled event silently and never blocks the JDA thread.

### 10.3 Things that keep it fast
- Compute event signals **once**, then do only cheap per-user arithmetic.
- Early exit: no opted-in users in the guild, or the channel is excluded → done in microseconds.
- Only opted-in members are cached (small memory footprint) and the DM channel id is cached per user.
- Clustering avoids sending 20 notifications for a 20-message incident.
- No synchronous database calls inside the scoring loop (everything needed is loaded once per event).
- JVM: ZGC (generational) or G1, `-XX:MaxRAMPercentage=70`, class-data sharing for faster start.

---

## 11. Reliability & failure handling

| Failure | Behaviour |
|---|---|
| Gateway disconnect | JDA resume/reconnect; F15 reconciliation after long gaps |
| DB unavailable | readiness = false; JDA events buffered in memory up to the queue bound, then dropped with a metric (the gateway cannot replay them) → alert; the reconciliation job backfills afterwards |
| Model slow/down | breaker → rules-only (F14) |
| Discord 429 | honor `retry_after`; global bucket prevents bursts |
| Discord 5xx | backoff + jitter, max 5 → DEAD |
| Poison event (exception in processing) | 3 attempts → `dead_letter` table with the error; never blocks the lane |
| Duplicate events after restart | unique keys on the journal, decisions and outbox |
| Clock skew/timezones | all storage in UTC; user tz only at presentation/decision for quiet hours |
| Deploy | graceful shutdown: stop the gateway, drain lanes (≤ 30 s), finish in-flight sends |

---

## 12. Security & privacy
- Least-privilege intents and permissions; secrets in a secret store; token rotation runbook.
- Encryption: TLS to DB and model; content AES-GCM at rest with key rotation support (key id stored with the ciphertext).
- Data minimization: author id + derived signals; content TTL ≤ 72 h; previews ≤ 200 characters.
- Model provider: data-processing terms checked; no training on submitted data; region noted. Off by default.
- Prompt injection: text treated as data; the model never chooses recipients or actions.
- Abuse: rate limits on commands and feedback; HMAC on components.
- Transparency: `/attention why`, a privacy notice in `/attention setup`, admin `/status`.
- Discord policy: no profiling or relationship inference, no training on content, purge on removal, honor deletion. Get written clarification from Discord before using the model on real servers.

---

## 13. Observability

| Metric | Type | Use |
|---|---|---|
| `events_ingested_total{guild,origin}` | counter | traffic |
| `events_dropped_total{code}` | counter | which V-ING checks fire |
| `stage_latency_seconds{stage}` | histogram | ingest, features, model, candidates, decide, dispatch, end_to_end |
| `queue_depth{lane}`, `queue_age_seconds{lane}` | gauge | backpressure |
| `candidates_per_event`, `candidate_overflow_total` | histogram/counter | index health |
| `decisions_total{outcome,reason}` | counter | product behaviour |
| `model_calls_total{result}`, `model_breaker_state` | counter/gauge | cost and health |
| `deliveries_total{status}`, `dm_closed_total` | counter | delivery health |
| `auth_denied_total{stage}` | counter | auth #1/#2/#3 working |
| `feedback_total{verdict,reason}` | counter | usefulness |
| `content_expired_pending` | gauge | privacy job health (must be ~0) |

Alerts: end-to-end p95 > 2 s for 10 min; any `DEAD` delivery spike; queue age P0 > 5 s; `content_expired_pending` > 0 for 1 h; model breaker open > 15 min.
Tracing: one trace per event (`event_id` as attribute) across stages; no content in spans.

---

## 14. Testing & acceptance

| Layer | What | Tool |
|---|---|---|
| Unit | features, rule compiler, scoring table, every V-xx check | JUnit 5, property tests (jqwik) for scoring bounds |
| Module | module boundaries, no cycles | Spring Modulith `ApplicationModules.verify()` |
| Contract | golden vectors: event → signals → per-persona decisions | JSON fixtures shared with the Rust challenger |
| Integration | migrations, outbox, SKIP LOCKED concurrency, purge completeness | Testcontainers Postgres |
| Discord adapter | JDA event → internal record mapping; interaction flows | mocked JDA objects + a private test guild |
| Permission matrix | roles × channel overwrites × threads × leave/join × revoke while pending | parameterized tests + test guild script |
| Replay | 1,000 labeled synthetic messages, 5 personas → precision/recall/notification rate vs a keyword baseline | replay CLI |
| Load | 100 ev/s for 1 h, 3× bursts, p95 budgets, memory stable | synthetic generator (no load on Discord) |
| Chaos | model down/slow, DB pause, 429 storms, restart mid-send | Toxiproxy, kill tests |

**Acceptance gates (all must pass before the demo):**
1. The same message gives different correct outcomes for ≥ 2 personas; a non-opted-in user gets nothing.
2. A user without channel access never gets a decision, a DM, a digest line or an inbox item.
3. A role revoked while a delivery is pending → cancelled; source deleted → pending cancelled, inbox hidden.
4. Duplicate gateway events and restarts → no duplicate DMs.
5. Model outage → rules-only, zero lost events, latency within budget.
6. Rate limits respected (no 429 storms), DMs closed handled.
7. `/attention forget` and bot removal → zero rows left for that scope.
8. Precision and urgent recall beat the keyword baseline on the synthetic set; notification volume ≤ 15 % of messages for the median persona (target, to be tuned).
9. Limited mode (F16): with `MESSAGE_CONTENT` off, no crash and no content-based decisions; mention and "Track this" paths still work.
10. Every interaction acknowledged in < 3 s at load (V-INT-01).

### 14.1 Requirement → flow → checks → tests (traceability)

This is required by the release standard in [references §11](../library/references.md#11--required-experiments-and-acceptance-evidence).

| Requirement | Flow | Checks | Test / experiment |
|---|---|---|---|
| R1 Only opted-in members are processed or notified | F3, F4, F12 | V-ENR-01..03, V-AUTH-01 | acceptance 1, 7 |
| R2 Never disclose a message to someone who can't see it | F4, F7, F9, F10 | V-AUTH-01..08, V-DLV-02 | permission matrix, acceptance 2–3, E06 |
| R3 Each member's settings drive their outcome | F3, F4 | V-RULE-*, V-DEC-03 | golden vectors, acceptance 1, E03 |
| R4 Important messages arrive fast | F4 | V-DEC-*, §10 budgets | load test, E07 |
| R5 Not too many notifications | F4, F9, F11 | V-DEC-05..07 | replay, E05 |
| R6 No duplicates, edits and deletes are handled | F5, F6, F15 | V-ING-07..08, V-DLV-01..02 | chaos, acceptance 3–4, E07 |
| R7 Works when the model is off or down | F14 | V-AI-01..07 | acceptance 5, E08 |
| R8 Works without the content intent | F16 | V-ING-10 | acceptance 9 |
| R9 Explainable decisions | F4, F8 | V-DEC-02 | `/attention why` tests |
| R10 Data deletion and minimization | F6, F12, F13 | V-PRIV-01..04 | acceptance 7, E10 |
| R11 Respect Discord limits and policy | all | V-DLV-06, V-INT-*, V-OPS-01 | acceptance 6, 10, policy checklist (M0) |

---

## 15. Repository layout & configuration

```
bot/
 ├─ pom.xml
 ├─ Dockerfile, docker-compose.yml (bot + postgres + prometheus + grafana)
 ├─ contracts/                         # JSON schemas + golden vectors (language-neutral)
 ├─ tools/replay-cli/                  # synthetic corpus replay + metrics report
 ├─ src/main/java/app/attention/
 │   ├─ AttentionBotApplication.java
 │   ├─ discordadapter/   (JdaConfig, GatewayListener, InteractionRouter, DiscordSender, mappers)
 │   ├─ guild/            (GuildPolicyService, AdminCommands)
 │   ├─ enrollment/       (EnrollmentService, AttentionSetupFlow)
 │   ├─ profile/          (ProfileService, RuleCompiler, RuleIndex)
 │   ├─ events/           (EventJournal, ClusterService, RetentionJob, Reconciler)
 │   ├─ understanding/    (FeatureExtractor, RuleSignalClassifier, SignalService)
 │   ├─ candidates/       (CandidateEngine)
 │   ├─ authorization/    (AccessChecker, PermissionCache, PermissionEventListener)
 │   ├─ inference/        (DecisionModel, RuleOnlyModel, JevModel, MockModel, ModelOutputValidator)
 │   ├─ attention/        (AttentionEngine, DecisionTable, Cooldowns, Explanations)
 │   ├─ delivery/         (OutboxRepository, Dispatcher, DigestJob, InboxQuery, FeedbackService, AuditLog)
 │   └─ common/ config/ observability/
 ├─ src/main/resources/
 │   ├─ application.yml
 │   ├─ db/migration/V1__init.sql …
 │   └─ lexicon/ (event-type terms, urgency terms, default topics)
 └─ src/test/java/… (unit, module, contract, integration, permission-matrix)
```

```yaml
attention:
  discord:
    token: ${DISCORD_BOT_TOKEN}
    intents: [GUILDS, GUILD_MESSAGES, MESSAGE_CONTENT, GUILD_MEMBERS]
  processing:
    lanes: { p0-threads: 8, p1-threads: 16, queue-capacity: 10000 }
    candidate-cap: 200              # batch size (DEV-19); ceiling 1000
    content-max-chars: 4000
  policy:
    version: 1
    weights: { relevance: 0.35, urgency-or-actionability: 0.45, explicit: 0.20 }   # see contracts/policy/policy-v1.json
    thresholds: { immediate: 0.85, digest: 0.65, inbox: 0.45 }
    min-confidence-immediate: 0.70
    cooldown: 15m
    default-hourly-cap: 6
  model:
    enabled: false
    provider: rules          # rules | jev | mock
    timeout: 800ms
    breaker: { failure-rate: 50, window: 20, open-wait: 30s }
  delivery:
    global-rps: 30
    max-attempts: 5
  security:
    content-key: ${CONTENT_KEY}
    component-hmac-key: ${COMPONENT_HMAC_KEY}
```

---

## 16. Build milestones (step by step)

Effort estimates are for one developer, only to help ordering.

| # | Milestone | Tasks | Exit criteria | Est. |
|---|---|---|---|---|
| M0 ✅ | Contracts & data ([bot/contracts](../../bot/contracts/README.md)) | JSON schemas (§8), lexicons, 1,000-message synthetic corpus with 5 personas + labels, golden vectors, policy checklist (DIS-09..12) | corpus + vectors committed; policy questions written down | 1 wk |
| M1 ✅ code | Skeleton (Docker/Compose moved to M2, when Postgres arrives) | Discord app, Maven project, JDA config with intents, health endpoints, `/admin status`, Compose stack | bot online in a private test guild | 3 d |
| M2 ✅ | Config & enrollment | Flyway V1, guild policy, channel policy, `/admin setup`, `/attention setup` + edit commands, audit | settings persist and are validated (V-CFG, V-ENR, V-RULE) | 1 wk |
| M3 ✅ | Ingestion | listeners for create/update/delete, journal, revisions, content encryption + TTL, lanes, reconciliation stub | V-ING tests green; excluded channels never stored | 1 wk |
| M4 ✅ | Candidates & auth | rule compiler + indexes, candidate engine, permission cache + invalidation listeners | permission-matrix tests green | 1 wk |
| M5 ✅ | Decide & deliver | features, rule signals, clustering, scoring table, outbox + LISTEN/NOTIFY, dispatcher, DM template with buttons | persona demo: right person gets the DM ≤ 2 s; others don't | 1.5 wk |
| M6 ✅ | Lifecycle | digest job, `/inbox`, `/attention why`, feedback + suggestions, edit/delete/revoke flows, pause/forget, guild removal purge | acceptance gates 1–4, 6–7 | 1.5 wk |
| M7 ✅ | Model adapter | `DecisionModel` SPI, Jev client (after verifying the API), validator, breaker, budget | gate 5; model on/off comparison report | 1 wk |
| M8 | Hardening | load + soak + chaos, metrics/alerts, security review, SBOM, docs | all gates green; benchmark report with raw data | 1 wk |
| M9 | Submission | demo script + video, README/install guide, architecture diagrams, ADRs, link to the native proposal | package complete | 3 d |

**Demo data rule:** all demo and test messages are synthetic, posted by test accounts (people you invite) or an allowlisted test webhook (V-ING-01) in a private test guild that you own. Don't use a real community's messages, even with consent (references policy gate).

**Optional after M8:** the Rust/Twilight challenger slice (ingest → rules → decision on the golden vectors), benchmarked per [bot-mvp-delivery](../architecture/bot-mvp-delivery.md#poc-acceptance-and-runtime-comparison).

---

## 17. Running cost (inputs for the estimate)

No prices are assumed here; fill these in when you choose a host and a model. The references cost model lists the same inputs.

| Cost driver | Formula / input | POC expectation |
|---|---|---|
| Compute | 1 container (2 vCPU / 2 GiB target) | fixed monthly |
| Database | managed Postgres, small tier; storage ≈ events × retention × ~1 KB + decisions × ~0.3 KB | small; dominated by retention days |
| Model calls | `messages/day × p(has candidates) × p(ambiguous) × price per call` | 0 in rule-only mode; aim for model calls on < 10 % of messages |
| Discord | free; the real limits are rate limits and intent approval | — |
| Observability | Prometheus/Grafana self-hosted, or a free tier | small |

Report cost per 1,000 processed messages and per useful notification (E08). Don't claim production costs from POC numbers.
