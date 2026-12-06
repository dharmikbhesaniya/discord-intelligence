# Track B — Native (built-in) Discord Intelligence: Technical Blueprint

Plan date: 2026-11-27. Status: **proposal for Discord. Not an official Discord product and not based on private internals.** Anything about Discord's current systems comes from public engineering posts (DIS-01…06 in [references](../library/references.md)) and is marked *assumed* where it hasn't been verified. Overview and locked decisions: [README](README.md). This consolidates [native-discord](../architecture/native-discord.md), [phoenix-native-performance](../architecture/phoenix-native-performance.md), [shared-intelligence](../architecture/shared-intelligence.md), [algorithm-catalogue](../architecture/algorithm-catalogue.md), chat1:4919–12035, chat6 and chat7.

**One-line definition:** Discord already decides who is *allowed* to receive a message. Discord Intelligence decides which of those authorized users *need to know* about it now, later, or never.

## Contents
1. What changes versus the bot
2. Pieces: the 12 logical services
3. Placement inside Discord
4. Application flows
5. Authorization model
6. Processing details and algorithms (by phase)
7. Near-real-time design
8. Data and storage
9. Validation and guardrails
10. Scale and capacity model
11. Reliability, rollout and experimentation
12. Client side (Phoenix / shared Rust core)
13. Metrics and go/no-go gates
14. Proposal plan (documents to write)

---

## 1. What changes versus the bot

| Topic | Bot (Track A) | Native (Track B) |
|---|---|---|
| Coverage | servers that install it | every server/channel the user can already see; no install |
| Event source | public Gateway, privileged intent | committed internal message events (outbox/CDC/stream) |
| Authorization | re-derived from gateway cache | Discord's authoritative permission service |
| Signals | explicit preferences only | explicit preferences + permitted first-party signals (opens, reads, mutes, dismissals), subject to Discord privacy review and user controls |
| Delivery | bot DM, digest | native inbox, existing push, realtime gateway events, client UI ("While you were away", badges) |
| Learning | none (policy) | ranking models trained under Discord's own privacy approvals |
| Scale target | POC (100 ev/s) | Discord scale; design rules matter more than numbers |

---

## 2. Pieces — the 12 logical services

These are logical boundaries. They can be co-deployed into fewer processes at launch. Everything outside this list is **reused** from Discord: gateway, sessions/relays, message service, permission service, push, notification settings, client.

| # | Service | Responsibility | Key inputs → outputs | Suggested tech (defer to Discord's stack) |
|---|---|---|---|---|
| 1 | **Event Intake** | consume committed message/thread/reaction/member/permission events; revision fencing, dedup, priority tagging | internal stream → `SourceEvent` | Rust, existing stream client |
| 2 | **Content Understanding** | features, event type, topics, entities, urgency, actionability, **once per event**; small model plus selective large model | `SourceEvent` → `EventSignals` | Rust features + Python/ONNX/Triton models |
| 3 | **Exceptional Event & Lifecycle** | clustering, anomaly vs baseline, velocity, propagation, lifecycle states, continuous rescoring triggers | events + engagement counters → `EventState`, E-Score | Rust/Flink-class stream processor |
| 4 | **Rule Service** | default and user rules, compile to indexes, versioning, conflicts | rules → compiled indexes | Rust/Go |
| 5 | **Preference & Profile Service** | explicit settings, per-server and global profile, multi-window interest affinities (where approved), fatigue state | settings + signals → profile | existing user-settings store + feature store |
| 6 | **Candidate Retrieval** | sources A–G (direct, channel, role, project, topic, semantic ANN, graph) → bounded candidate set | `EventSignals` + indexes → candidates | Rust, inverted indexes, RoaringBitmap, HNSW (scoped) |
| 7 | **Authorization Adapter** | thin client over Discord's permission service: batch `canView(users, channel)`, epoch/version, invalidation feed | candidates → eligible audience | wraps existing service, never reimplements it |
| 8 | **Ranking Service** | light ranker for all eligible candidates, heavy ranker for the top-K; multi-head predictions; calibration | eligible + features → R-Score, heads | LightGBM/XGBoost → PyTorch/JAX transformer via Triton |
| 9 | **Decision & Policy** | D-Score, Miss Cost, hard rules, quiet hours, fatigue budget, diversity/MMR, dedup, explanations | scores → `Decision` | Rust, deterministic |
| 10 | **Delivery & Inbox** | durable per-user inbox projection, push selection, realtime event to active sessions, digest, cancellation and revocation | `Decision` → inbox/push/realtime | existing push + gateway dispatch; inbox store |
| 11 | **Feedback & Signal Service** | explicit feedback, permitted implicit signals, label pipeline, "why didn't you tell me?" misses | client events → signals, labels | existing analytics pipeline |
| 12 | **Experimentation & Config** | feature flags, cohorts, shadow mode, policy/model/rule versions, kill switch | — | existing experimentation platform |

Plus an offline layer (not a hot-path service): training pipelines, evaluation sets, analytics (ClickHouse/Pinot-class), model registry.

---

## 3. Placement inside Discord

```mermaid
flowchart TD
 C[Client] -->|send| GW[Gateway / API]
 GW --> MS[Message Service]
 MS --> DB[(Message storage - ScyllaDB per public posts)]
 MS --> FO[Normal fan-out: guild process -> relays -> sessions]
 FO --> C
 MS -. committed event .-> S1[1 Event Intake]
 S1 --> S2[2 Content Understanding]
 S2 --> S3[3 Exceptional Event & Lifecycle]
 S2 --> S6[6 Candidate Retrieval]
 S4[4 Rule Service] --> S6
 S5[5 Preference & Profile] --> S6
 S6 --> S7[7 Authorization Adapter]
 PERM[(Discord permission service)] --> S7
 S7 --> S8[8 Ranking]
 S3 --> S8
 S8 --> S9[9 Decision & Policy]
 S5 --> S9
 S9 --> S10[10 Delivery & Inbox]
 S10 -->|realtime event| FO
 S10 --> PUSH[Existing push]
 C -->|feedback, opens| S11[11 Feedback & Signals]
 S11 --> S5
 S12[12 Experimentation] -.-> S2 & S8 & S9
```

Rules of placement:
- **Never synchronous** with message create: no new dependency on the chat write path, and no AI on it.
- **Never inside** the Gateway, message DB or session layer. The service subscribes to committed events.
- **Isolation:** if any intelligence service fails, chat keeps working; there's a kill switch per cohort.
- **Reuse** sessions/relays for delivery; don't build a second realtime network.

---

## 4. Application flows

### N-F1 Enable feature
User → Settings → "Need-to-Know" on (default off in the beta) → choose sensitivity (threshold), categories, quiet hours, per-server overrides → stored in the Preference Service. Server admins can disable intelligence for their server (server-level policy). Private channels/DMs are out of scope for V1.

### N-F2 Message → need-to-know (main path)
1. Message Service commits the message and emits `MESSAGE_CREATED(rev)` → Event Intake (ordered per channel; revision fenced).
2. Cheap gate: server intelligence enabled, channel type supported, not system/bot (unless an allowlisted integration), at least one enabled user could be eligible (bitmap check) — else stop.
3. Content Understanding → `EventSignals` (small model; large model only if uncertain and high value).
4. Lifecycle: attach to or create a cluster; update velocity/baselines; compute E-Score; set state.
5. Candidate Retrieval: union of sources A–G with per-source budgets → ≤ N candidates (e.g. 1,000).
6. Authorization Adapter: batch `canView` → eligible ∩ enabled.
7. Ranking: light ranker on all eligible; heavy ranker on the top-K (e.g. 50).
8. Decision & Policy: hard rules → D-Score → fatigue/quiet hours/diversity → outcome per user.
9. Delivery: final auth check → inbox projection (always) + push/realtime (IMMEDIATE only) → client shows the card with "Why you're seeing this".

### N-F3 Exceptional event (no rule matches, but something is happening)
Engagement anomaly (reply/reaction velocity, unique participants, cross-channel references) ≫ the channel's baseline → state `EMERGING` → audience expansion (people in related channels/roles/projects with access) → ranked → mostly INBOX/feed, push only if E and R are both high. Continuous rescoring on new evidence; one push max unless there's a material escalation.

### N-F4 Edit / delete
New revision → rescore, and cancel or replace undelivered items. Delete → tombstone, remove inbox items and derived content, cancel pushes.

### N-F5 Permission change
Permission service emits invalidations (role, overwrite, membership, thread) → Authorization Adapter bumps the epoch → Delivery revalidates pending items and inbox entries for the affected scope → hide/remove. Inbox reads always re-check.

### N-F6 Open / feedback
The client sends open/dismiss/useful/not-useful/mute events → Feedback Service → profile and fatigue updates (online), plus training labels (offline, sampled, privacy-approved). "Why didn't you tell me?" becomes a positive label for missed items.

### N-F7 Catch-up ("While you were away")
On session resume, the client asks for the inbox delta since its cursor → ranked, re-authorized list grouped by server/event type → optional LLM summary for selected clusters only (with citations to source messages).

### N-F8 Degraded mode
Lag over threshold → skip the heavy ranker → skip the model (rules + light ranker) → INBOX-only (no push) → disable per cohort. Chat is never affected.

---

## 5. Authorization model

- **Order:** Access → Eligibility → Relevance → Notification. Never relevance first.
- **Three checks:** (1) eligibility before ranking, (2) final check at delivery, (3) check at read/open.
- **Source of truth:** Discord's permission service (roles, overwrites, threads, timeouts, bans, guild membership). The intelligence system holds only short-lived, epoch-tagged snapshots.
- **Audience as a predicate:** for huge channels, the audience is `guild ∧ channel_permission ∧ (role|topic|project)`, evaluated lazily. Never materialize millions of rows per message.
- **No leakage through derived data:** summaries, embeddings, cluster labels and "social proof" may only include content from sources the specific viewer can access. A cluster spanning private and public channels is split per viewer, or suppressed.
- **Graph/ranking never authorize.** A strong affinity can't make an inaccessible message visible.
- **Fail closed** when permissions are unknown.

---

## 6. Processing details & algorithms (by phase)

Algorithm IDs refer to the [algorithm catalogue](../architecture/algorithm-catalogue.md) (A01–J10).

| Phase | Capabilities | Algorithms |
|---|---|---|
| **P0 – MVP** | event classification, explicit + default rules, authorization, keyword/topic retrieval, basic ranking, dedup, notification policy, inbox | multi-label classifier (A02), NER (A03), inverted index + rule compiler, LR/GBDT light ranker, SimHash/MinHash dedup (H-family), token-bucket fatigue (I-family) |
| **P1 – Personalization** | permitted behavioural affinities, graph sources, semantic retrieval, light ML, feedback loop | time-decayed affinity `A(t)=A0·e^(−λt)` with multi-window memory (5 m…90 d), two-tower ANN (D01), interaction graph edges (reply/mention/thread), multi-interest `R=max_i sim(u_i,e)`, calibration |
| **P2 – Exceptional events** | clustering, anomaly, propagation, continuous rescoring, Miss Cost | robust Z-score / EWMA / CUSUM on exposure-normalized baselines, velocity/acceleration, burst detection, audience-quality weighting, lifecycle state machine |
| **P3 – Advanced** | transformer heavy ranker on action sequences, multi-task heads, counterfactual evaluation, adaptive retrieval budgets | Phoenix-style sequence model (inspired, not copied), IPS/off-policy evaluation, contextual bandits for inbox ordering only (never for critical alerts) |

**Scores:** E-Score (global significance), R-Score (per-user relevance), D-Score (interrupt now?). See [README §4.4](README.md#44-native-extension-erd).
**Objective:** maximize information the user would regret missing, minus interruption cost and fatigue. Do **not** optimize engagement.
**Diversity:** `MMR(e) = λ·R(e,u) − (1−λ)·max_{s∈S} sim(e,s)`; critical events exempt.
**LLM use:** summaries, explanations and ambiguous high-value classification only. Never per message, never for authorization, never choosing recipients.

---

## 7. Near-real-time design

| Stage | Target (proposal, unmeasured) | Technique |
|---|---|---|
| Commit → Event Intake | ≤ 50 ms | subscribe to the existing committed stream; per-channel partitions; hot channels sub-bucketed with a sequencer |
| Understanding (small model) | ≤ 30 ms | batched ONNX inference on CPU/GPU; features in Rust |
| Candidates + auth | ≤ 30 ms | bitmaps for enabled users per guild; batched permission checks; per-source budgets |
| Light ranking | ≤ 20 ms | GBDT over hydrated features from an in-memory feature store |
| Heavy ranking (top-K only) | ≤ 100 ms | GPU serving, dynamic batching; skipped under pressure |
| Decision + inbox write | ≤ 20 ms | deterministic; partitioned by user |
| Delivery to active session | existing realtime path | session registry → gateway/relay → client |
| **Hot path total** | **≤ 300 ms p95 internal; ≤ 5 s alert visible** | |
| Deep path (LLM summary, rescoring) | seconds | async; updates the existing inbox item |

Principles: two paths (hot = rules + small models; deep = async enrichment); priority lanes (critical, normal, background); backpressure by shedding the heavy ranker first; per-tenant (guild) budgets so one viral server can't starve others; fan-out modes by audience size (targeted 1–100, segment 100–10k, broadcast 10k+ with eligibility rules instead of per-user AI).

---

## 8. Data & storage

| Data | Level | Store (assumed/proposed) | Retention |
|---|---|---|---|
| Raw messages | existing | Discord message storage (unchanged) | existing policy |
| `EventSignals` / `EventState` | per event | partitioned KV (ScyllaDB-class, time-bucketed) | short (days–weeks) |
| Rule indexes | per guild / user | in-memory, rebuilt from the rule store | live |
| Preferences / profile | per user | existing settings store + feature store (Redis-class online) | until changed/deleted |
| Affinities / fatigue | per user | online feature store, multi-window | bounded windows |
| Decisions | per user × event | partitioned by user | short; aggregated for evaluation |
| Inbox projection | per user | partitioned by user, cursor-based | 7–30 days |
| Signals / labels | per user | analytics warehouse (sampled, privacy-approved) | per data policy |
| Models | — | model registry | versioned |

Envelope fields on every derived item: `source_ref`, `revision`, `auth_epoch`, `policy_version`, `model_version`, `reason_codes`, `expires_at`. Deletion of a source propagates to all derived items.

---

## 9. Validation & guardrails

| Area | Checks |
|---|---|
| Intake | revision fencing, dedup, supported types, server/user enabled, per-tenant budgets |
| Understanding | output schema, enum/range checks, calibration monitoring, injection-safe prompts (content is data), redaction before any LLM |
| Retrieval | per-source caps, total candidate cap, no global scans, scoped ANN (per server/channel scope) |
| Authorization | the three checks (§5), epoch match, fail closed, no cross-scope context in summaries/embeddings |
| Decision | hard rules first, confidence floor for push, quiet hours, fatigue budget, cooldowns, dedup, critical exemption, no exploration on critical items |
| Delivery | idempotency per (event, revision, user, surface), cancellation on delete/revoke/resolve, push rate caps |
| Privacy | opt-in, transparency ("why"), per-server opt-out, delete/reset learned data, no training without approval, regional rules (GDPR/DSA) |
| Safety | abuse/manipulation resistance (reaction brigading can't trigger pushes alone), minimum audience-quality thresholds |

---

## 10. Scale & capacity model

Variables: `M` messages/s, `p_m` meaningful-event ratio, `K` average candidates per meaningful event, `p_h` heavy-rank ratio, `N` notifications.

```
Understanding load  ≈ M · p_gate                       (cheap, once per event)
Personalization     ≈ M · p_m · K                      (light ranker pairs)
Heavy inference     ≈ M · p_m · K · p_h                (GPU budget)
Push volume         ≈ bounded by per-user fatigue budget, not by M
```

Illustrative example (not data): 1M messages → 10 % meaningful (100k) → 100 candidates each (10M light pairs) → 2 % heavy (200k) → push only within user budgets. Load tests: 1×, 5×, 20× traffic; a viral guild; a 5-minute model outage; 1M-event lag recovery; reconnect storms; permission-change storms.

---

## 11. Reliability, rollout & experimentation

- **Rollout:** synthetic replay → offline labeled evaluation → shadow mode (decisions computed, not delivered) → internal opt-in cohort → limited guild/user cohorts → percentage rollout (1 → 5 → 10 → 25 → 50 → 100 %) → GA.
- **Kill switches:** global, per service, per cohort, per server.
- **Versioning:** every decision records rule/policy/model versions; any version can be rolled back.
- **Experiments:** rules-only vs +light ML vs +graph vs +semantic. Experiment on ordering and thresholds, never on permissions, and never hide critical alerts to collect labels.
- **Reliability:** at-least-once intake + idempotent writes; dead-letter + reconciliation; per-tenant isolation; chat SLOs are never coupled.

---

## 12. Client side (Phoenix-aligned shared Rust core)

Based on public statements about Discord moving shared client logic to Rust (see [phoenix-native-performance](../architecture/phoenix-native-performance.md); verify before citing).

- The server is authoritative for permissions, ranking and the inbox. The client holds a bounded local projection, incremental sync by cursor, presentation and local display suppression.
- Envelope: account scope, source ref, revision, auth epoch, decision version, reason codes, delivery class, expiry, cursor.
- On revocation or logout, remove local items and previews. When offline and access is unknown, hide previews until revalidated.
- Budgets (hypotheses): ≤ 10 MiB steady memory for 500 inbox items, ≤ 2 MiB compressed install increment, no polling, no UI-thread inference, no per-message FFI chatter.

---

## 13. Metrics & go/no-go gates

| Metric | Gate |
|---|---|
| Authorization violations | **0** in adversarial tests and production sampling |
| Critical-event recall (labeled) | ≥ agreed target before push is enabled |
| Need-to-Know precision | ≥ agreed target; calibrated |
| Notification burden (pushes/user/day) | within budget; no increase in notification disablement |
| User-regretted misses ("why didn't you tell me?") | decreasing vs control |
| Time-to-important-information | decreasing vs control |
| Chat SLO impact | no measurable p99 regression |
| Cost per useful notification | within approved budget |

Evidence for these gates comes from experiments E01–E10 in [references §11](../library/references.md#11--required-experiments-and-acceptance-evidence). E02 (retrieval), E03 (ranking), E04 (lifecycle) and E06 (revocation) matter most for the native design. The bot POC can supply only E01, E05 and E06–E08 style evidence on synthetic data. Native-scale numbers need Discord's own shadow-mode measurements.

---

## 14. Proposal plan (documents to write)

| Step | Document | Content | Depends on |
|---|---|---|---|
| N1 | **Proposal (15–25 pp)** | problem, user evidence, concept, why native, privacy stance, MVP scope, rollout, metrics, rough cost (chat6 estimates labeled as estimates) | review + this blueprint |
| N2 | **LLD (50–100+ pp)** | the 12 services, contracts, flows, authorization, algorithms P0–P3, capacity, reliability, rollout, risks | bot POC results (M8/M9) |
| N3 | Appendices | ERD, sequence diagrams, event schemas, scoring formulas, capacity model, threat model, research records | references library |
| N4 | Full report (optional) | the 44-part [master index](../report/master-index.md); write only after N1–N3 are reviewed | N1–N3 |

Rules for the documents: cite public sources for every claim about Discord or X; label everything else "proposed"; use the bot POC only as evidence of *usefulness and decision quality*, not of native scale; anonymize all examples (no real names).
