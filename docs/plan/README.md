# Discord Intelligence — Technical Plan (master)

Plan date: 2026-11-27. Status: **plan only — nothing is implemented yet.**

This folder turns everything gathered so far into one buildable plan:

| File | What it covers |
|---|---|
| **README.md** (this file) | Big picture, the shared intelligence core, the one canonical scoring spec, how many services, the delivery plan |
| [bot-technical-blueprint.md](bot-technical-blueprint.md) | **Track A — external Discord bot**: tech stack, modules, every application flow, data model, contracts, full validation catalogue, near-real-time design, testing, build milestones |
| [review-findings.md](review-findings.md) | Review of all existing documents against this plan, plus the log of fixes made to the plan |
| [native-technical-blueprint.md](native-technical-blueprint.md) | **Track B — native built-in Discord Intelligence**: logical services, placement inside Discord, flows, authorization, realtime path, algorithms by phase, rollout |

Sources gathered: the 8 chat exports ([review](../review/full-chat-review.md), [crosswalk](../review/conversation-crosswalk.md)), [shared-intelligence](../architecture/shared-intelligence.md), [external-bot](../architecture/external-bot.md), [bot-mvp-delivery](../architecture/bot-mvp-delivery.md), [native-discord](../architecture/native-discord.md), [phoenix-native-performance](../architecture/phoenix-native-performance.md), [algorithm-catalogue](../architecture/algorithm-catalogue.md), [references + policy gate](../library/references.md), [report index](../report/master-index.md).

---

## 1. Decisions this plan locks in

These settle the contradictions found in the chat review (§8 of that file). Change them only on purpose.

| # | Decision | Why |
|---|---|---|
| D1 | **Two separate products.** Track A (bot) is built in [bot/](../../bot/); Track B (native) is a proposal document. They share only the *concepts* of the intelligence core, not code paths, data or credentials. | The chats mixed them repeatedly. |
| D2 | **Bot = explicit preferences only.** No behavioural learning, no inferred interests, no relationship/people graph from API data, no model training on Discord content. Feedback changes settings only when the user accepts a *suggestion*. | Discord Developer Policy gate (DIS-09) supersedes chat8's learning ideas. |
| D3 | **Bot V1 = one modular-monolith process + PostgreSQL.** Redis optional, Kafka/K8s later and only when measured. | chat8 + bot-mvp-delivery; avoid the 14-service chat4 design for a POC. |
| D4 | **Java 21 + Spring Boot 4 + JDA 6** baseline (current versions as of M1); Rust/Twilight only as a benchmarked challenger slice. | Existing ADR candidate in bot-mvp-delivery. |
| D5 | **Rule-only mode is the default.** A structured model (TypeSafe Jev, unverified) is an *optional* adapter behind a `DecisionModel` interface, switched on per guild only after data-transfer review. | Jev claims are unverified; must not block the POC. |
| D6 | **Authorization twice:** eligibility filter before any per-user work, and a fresh check immediately before delivery (and again when an inbox item is opened). Fail closed. | Resolves the "auth first vs auth last" conflict. |
| D7 | **Event-level signals once, per-user relevance only for candidates.** Never message × all members × AI. | Every chat agrees on this. |
| D8 | **One scoring spec** (§4) with one threshold table, versioned as `policy_version`. | Seven threshold sets existed. |
| D9 | **Native track optimizes "regret of missing" (Miss Cost), not engagement**, and uses the E/R/D three-score split. | chat1 X-research conclusion. |
| D10 | **Need-to-Know notifications are the first feature in both tracks.** Summaries, feed, search, agents come later. | Roadmap conflicts resolved. |

---

## 2. The whole system on one page

```mermaid
flowchart LR
 subgraph A[Track A - External bot - buildable now]
  DG[Discord Gateway + REST] --> BOT[Bot process: 11 modules]
  BOT --> PG[(PostgreSQL)]
  BOT --> DG
  BOT -. optional .-> JEV[Structured model adapter]
 end
 subgraph B[Track B - Native Discord - proposal]
  MS[Discord Message Service] -->|committed events| IS[Intelligence services x12]
  IS --> AU[Discord authorization]
  IS --> RT[Discord sessions / relays / inbox / push]
 end
 CORE[[Shared concepts: rules, candidates, scoring, dedup, fatigue, explanations, feedback]]
 CORE -.-> BOT
 CORE -.-> IS
```

### How many services?

| Track / stage | Deployable services | Internal modules / logical services | Stores |
|---|---:|---:|---|
| **Bot V1 (MVP / POC)** | **1** (`attention-bot`) | **11 modules** (see bot blueprint §3) | PostgreSQL (+ optional Redis) |
| **Bot V2 (scale-out, only on evidence)** | **5** + a log (`gateway-ingestor`, `intelligence-worker`, `delivery-dispatcher`, `interaction-api`, `scheduler`) | same 11 modules, regrouped | PostgreSQL, Redis, Kafka/Redpanda |
| **Native (Discord-owned)** | **12 logical services** (may be co-deployed into fewer) + reuse of Discord's existing gateway, auth, sessions, push | see native blueprint §2 | Discord's existing stores + derived stores |

The bot has **zero microservices by design** in V1: one process is easier to test, demo and keep correct, and it comfortably covers POC traffic (target 100 events/s on 2 vCPU / 2 GiB — a test target, not a measurement).

---

## 3. Shared intelligence core (concepts used by both tracks)

### 3.1 Processing pipeline (canonical order)

| # | Stage | Input → Output | Cost class | Must never |
|---|---|---|---|---|
| 1 | **Ingest** | platform event → normalized `SourceEvent` (+ revision) | O(1), no AI | block chat / Discord |
| 2 | **Gate (event-level)** | Is this source allowed at all? guild enabled, channel included, not bot/self, not system message | O(1) | process excluded channels |
| 3 | **Dedup / revision fence** | drop duplicates and stale revisions | O(1) | double-process |
| 4 | **Feature extraction** | deterministic features (mentions, reply, thread, links, dates, urgency lexicon, code, @everyone) | µs–ms | call a model |
| 5 | **Event understanding** | `EventSignals`: event_type, topics, urgency, actionability, confidence — **once per event** | rules, optional model | run per user |
| 6 | **Conversation grouping** | attach to an event cluster (incident thread, meeting thread) | ms | notify every message of a burst |
| 7 | **Candidate generation** | which users *might* care (rule/interest indexes, mentions, subscriptions) | indexed lookups | scan all members |
| 8 | **Eligibility (auth #1)** | intersect with opted-in + can-view-source | cache lookups | rank unauthorized users |
| 9 | **Personal scoring** | per candidate: relevance × signals × explicit rules → score + reasons | ms per user | let AI grant access |
| 10 | **Decision policy** | IMMEDIATE / DIGEST / INBOX / SUPPRESS, after hard rules, quiet hours, fatigue, cooldown | ms | be non-deterministic |
| 11 | **Final authorization (auth #2)** | re-check access at send time; cancel if denied/unknown | cache / service | send on stale permission |
| 12 | **Delivery** | DM / digest / inbox / (native: push, realtime) via idempotent outbox | network | send twice |
| 13 | **Feedback** | Useful / Not useful + reason → evaluation data; *suggest* settings change | async | silently rewrite rules |

### 3.2 Default event taxonomy (V1)

`DIRECT_REQUEST`, `QUESTION`, `INCIDENT`, `SECURITY_ALERT`, `ANNOUNCEMENT`, `DECISION`, `DEADLINE`, `MEETING`, `EVENT` (hackathon, workshop, AMA, webinar), `RELEASE` / `DEPLOYMENT`, `TASK`, `DISCUSSION`, `SOCIAL`, `OTHER`.

### 3.3 Rule model (both tracks)

A rule = **scope** (guild / channel / user) + **condition** (topic, keyword, channel, person-declared-by-user, event type, role mention, regex, WHEN ALL / WHEN ANY) + **action** (`ALWAYS`, `BOOST(+n)`, `MUTE(−n)`, `NEVER`) + **priority** + **version**. Rules are *compiled* into indexes; they are never interpreted one by one per message.

Precedence (highest first): **Authorization/privacy → user `NEVER` → user `ALWAYS` → user boosts/mutes → server defaults → model signals → score thresholds.**
Server policy decides *what may be processed*; the user decides *what matters to them*.

---

## 4. Canonical scoring spec (`policy_version = 1`)

All values are **initial parameters to be tuned on the labeled evaluation set**, not validated numbers.

### 4.1 Signals (0..1)

| Signal | Level | Source (bot) | Source (native) |
|---|---|---|---|
| `urgency` U | event | lexicon + time expressions; optional model | model |
| `actionability` A (M8: capped at 0.3 for members *not* mentioned in a request/task addressed to others) | event | direct request / assignment / question patterns; optional model | model |
| `significance` S | event | event-type prior (incident 0.9, social 0.1…) | E-Score (§native) |
| `relevance` R (M8: for a **critical** incident/security alert in an event type the member follows, R ≥ 0.8) | user | overlap of event topics/channel/type with the user's **declared** interests; optional model for ambiguous cases | learned R-Score |
| `explicit` X | user | strongest matching explicit preference: ALWAYS rule 1.0, BOOST rule 0.6–0.9, follows author 0.7, event type selected in profile 0.6, channel marked important 0.6 (M8), none 0 | same |
| `confidence` C | event | rule certainty or model confidence | model calibration |

### 4.2 Attention score (bot) — one formula

```
score = round3(clamp01(0.35·R + 0.45·max(U, A) + 0.20·X))      # decimal arithmetic, HALF_UP to 3 decimals, before any comparison
if S ≤ 0.2 (SOCIAL / OTHER) and no ALWAYS rule:  score = min(score, 0.64)   # low-significance chatter is never pushed
```

`max(U, A)` = "needs attention now": an incident is urgent but rarely a request, and a request is actionable but rarely urgent. With separate weights (an earlier draft used 0.25·U + 0.20·A), a critical incident in the user's own area could not reach IMMEDIATE; the golden cases caught this.

**Critical event** (used below) = `event_type ∈ {INCIDENT, SECURITY_ALERT}` **and** `U ≥ 0.9`.

### 4.3 Decision table

**Current: `policy_version = 2`** (v1 plus the relevance floors in Part 1b).

**Part 1 — base outcome:** the first matching row wins.

| Step | Condition | Base outcome |
|---|---|---|
| 1 | Not opted in, paused, or cannot view source | `DROP` (no record of content) |
| 2 | User rule `NEVER` matches | `SUPPRESS` |
| 3 | User was already pinged by Discord itself (direct @mention) and has "skip native pings" on | `SUPPRESS` (avoid duplicate) |
| 4 | User rule `ALWAYS` matches | `IMMEDIATE` (marked `rule_forced`) |
| 5 | `score ≥ 0.85` | `IMMEDIATE` |
| 6 | `0.65 ≤ score < 0.85` | `DIGEST` |
| 7 | `0.45 ≤ score < 0.65` | `INBOX` (visible in `/inbox`, never pushed) |
| 8 | `score < 0.45` | `SUPPRESS` |

**Part 1b — relevance floors (policy v2):** only lift `SUPPRESS`/`INBOX`, never create a push, and never apply to low-significance types (SOCIAL, OTHER). `match = max(R, X)`.

| Step | Condition | Result |
|---|---|---|
| 8a | `R ≥ 0.8` and `X ≥ 0.6` (strong match plus a followed event type or keyword) | at least `DIGEST` (`RELEVANCE_FLOOR_DIGEST`) |
| 8b | base `SUPPRESS` and `match ≥ 0.6` (the member's own explicit topic, keyword, channel, role or event type) | `INBOX` (`RELEVANCE_FLOOR_INBOX`) |

Why: the score weights urgency heavily, which is right for pushes, but without it the maximum is 0.55, so relevant-but-calm messages (a decision in your own area, a meeting change you follow) were suppressed entirely. Found by the M5 corpus run (finding P32).

**Part 2 — downgrades:** applied in order, only to an `IMMEDIATE` base outcome.

| Step | Condition | Result |
|---|---|---|
| 9 | `C < 0.70` and not `rule_forced` (an explicit ALWAYS rule is deterministic, so confidence doesn't apply) | `DIGEST` |
| 10 | Event is backfill or older than 15 min | `DIGEST` |
| 11 | Inside the user's quiet hours and not critical | `DIGEST` |
| 12 | Cooldown active for the same cluster or topic (15 min) and not an escalation | merge into the existing notification thread / `DIGEST` |
| 13 | User's hourly cap reached (default 6/h) and not critical | `DIGEST` |
| 14 | User's delivery mode: `IMPORTANT_ONLY` keeps IMMEDIATE only if critical or `rule_forced`; `DIGEST_ONLY` keeps it only if critical; otherwise `DIGEST` | `DIGEST` |

**Part 3 — Quiet mode.** If the user's delivery mode is `QUIET`, any `IMMEDIATE` or `DIGEST` outcome becomes `INBOX`: nothing is pushed and no digest is sent; items are only visible in `/inbox`. The default mode is `IMMEDIATE`, which changes nothing.

Machine-readable copy of this spec: [bot/contracts/policy/policy-v1.json](../../bot/contracts/policy/policy-v1.json). Golden test cases: [bot/contracts/golden/decision-cases.json](../../bot/contracts/golden/decision-cases.json).

Every decision stores: `score`, each component, `reason_codes[]`, `policy_version`, `rule_versions`, `model_version` — this feeds the "Why you're seeing this" text.

### 4.4 Native extension (E/R/D)

- **E-Score** (event significance, global) = `100·(0.30·S + 0.20·Novelty + 0.15·Velocity + 0.15·U + 0.10·A + 0.10·SourceReliability)`
- **R-Score** (relevance to this user) = learned ranker over explicit + permitted behavioural signals
- **D-Score** (interrupt *now*?) = f(E, R, MissCost, fatigue, presence, quiet hours)
- Utility objective: `P(useful) · MissCost − interruption cost − fatigue`. Critical events are exempt from diversity penalties.

---

## 5. Near-real-time — what "fast" means here

| Path | Bot target (p95, test target) | Native target (proposal) |
|---|---|---|
| Ingest → decision, rule-only | ≤ 100 ms in-process | ≤ 100 ms internal |
| Ingest → decision with model | ≤ 1 s (model timeout 800 ms, then rule fallback) | ≤ 300 ms hot path; deep path seconds |
| Decision → DM visible to user | ≤ 2 s total for `IMMEDIATE` | ≤ 5 s alert latency via existing push/realtime |
| Digest | batched at user's chosen time | scheduled / on open |

How both tracks achieve it: async off the chat path, compute event signals once, indexed candidate lookup, in-memory permission state, bounded queues with **priority lanes** (P0 critical → P3 background), hard timeouts + circuit breakers on any model, transactional outbox with instant wake-up, and degrading to rules-only under pressure instead of falling behind.

---

## 6. Delivery plan (both tracks)

```mermaid
flowchart LR
 M0[M0 Contracts + synthetic corpus] --> M1[M1 Bot skeleton + commands]
 M1 --> M2[M2 Persistence + enrollment]
 M2 --> M3[M3 Ingestion + journal]
 M3 --> M4[M4 Rules + candidates + auth]
 M4 --> M5[M5 Scoring + decision + outbox + DM]
 M5 --> M6[M6 Digest, inbox, feedback, revocation]
 M6 --> M7[M7 Optional model adapter]
 M7 --> M8[M8 Hardening, load, security]
 M8 --> M9[M9 Demo + submission package]
 M0 --> N1[N1 Native proposal 15-25 pp]
 M9 --> N2[N2 Native LLD with POC evidence]
```

| Milestone | Exit criteria (summary) — full detail in bot blueprint §14 |
|---|---|
| M0 | JSON contracts, golden test vectors, 1,000-message labeled synthetic corpus, policy review checklist done |
| M1–M2 | Bot installs in a private test guild, `/admin` and `/attention` work, settings persist |
| M3 | Every message in included channels journaled once, edits/deletes tracked, nothing processed from excluded channels |
| M4 | Two users get different candidate sets; unauthorized user never appears |
| M5 | "Production Redis is down" reaches the DevOps persona as a DM in ≤ 2 s; designer persona gets nothing |
| M6 | Digest at chosen time, `/inbox`, feedback suggestions, role revoke cancels pending items |
| M7 | Model adapter behind flag; model outage → rules-only with no lost events |
| M8 | Load 100 ev/s, 1 h soak, chaos tests, permission-matrix tests all green |
| M9 | Demo video/script, README, architecture + benchmark report, native proposal linked |

Native work (N1, N2) runs in parallel as writing; it should cite POC evidence rather than claim Discord-scale numbers.

**Experiments and evidence.** The milestones produce the evidence for experiments E01–E10 in [references §11](../library/references.md#11--required-experiments-and-acceptance-evidence): E01, E02, E03 and E05 from the replay CLI (M5–M6), E06 and E07 from the permission-matrix and chaos tests (M4, M8), E08 from the model on/off comparison (M7), and E10 from the security review (M8). E09 (user interviews) and E04 (lifecycle rescoring) need separate work and are not covered by the POC. The "release standard" in [references §11](../library/references.md#11--required-experiments-and-acceptance-evidence) is the bar for the submission package.

Review of the existing documents and a log of changes to this plan: [review-findings.md](review-findings.md).

---

## 7. Open questions only you can answer

1. **Demo persona:** company/engineering server (incidents, deploys) or community/hackathon server? (Plan assumes engineering server with 5 personas.)
2. **Model:** is TypeSafe Jev real and available to you (API key, pricing, data retention)? If not, rule-only POC or another structured-output model?
3. **Message content intent:** will the POC stay under 10,000 users who can see the app (toggle in portal; Discord's rule since 10 June 2026, previously 100 servers), or do you need privileged-intent review?
4. **Hosting:** local Docker for the demo, or a cloud host (the chats suggested AWS ECS)?
5. **Repo visibility:** this repo is public; raw chat exports contain personal details — keep, move, or redact?
