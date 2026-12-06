# Review findings (2026-12-06)

A full review of every document in the repository against the plan in this folder. Findings E1–E9 in existing files were **applied** on 2026-12-06 at the user's request; for E3/E4 a pointer to the name mapping was added instead of renaming, because no naming set has been chosen yet. E10–E11 still need a decision or verification. Issues in the plan files themselves were fixed directly and are logged in §2.

## 1. Existing documents — findings (not changed)

| # | File | Finding | Suggested fix |
|---|---|---|---|
| E1 | [README.md](../../README.md) | Says "22 reconstructed Mermaid diagrams"; the architecture files now contain **26** (external-bot 7, native-discord 8, shared-intelligence 7, bot-mvp-delivery 2, phoenix-native-performance 2). The later two files added 4. | Change to 26, or drop the number. |
| E2 | [README.md](../../README.md) | Doesn't link the new [review](../review/full-chat-review.md) or [plan](README.md) folder. | Add two lines under "Documentation". |
| E3 | [external-bot.md B02](../architecture/external-bot.md#b02--installation-and-individual-enrollment) | Command names `/setup`, `/rules`, `/preferences`, `/digest`, `/pause`, `/forget` differ from the plan's `/attention …` group. | Pick one set. Mapping is in [bot blueprint §4.3](bot-technical-blueprint.md#43-commands-and-components). |
| E4 | [bot-mvp-delivery](../architecture/bot-mvp-delivery.md#implementation-modules-and-sequence) | Module names differ from the blueprint's 11 modules (same scope, different split). | Pick one naming before coding. Mapping is in [bot blueprint §3](bot-technical-blueprint.md#3-pieces--the-11-modules). |
| E5 | [external-bot.md B01](../architecture/external-bot.md#b01--product-boundary-and-deployment) | Diagram includes an "Optional personal dashboard"; the plan has no dashboard in V1. Not a contradiction ("optional"), but it widens scope. | Mark the dashboard as V2. |
| E6 | [shared-intelligence S04](../architecture/shared-intelligence.md#s04--personal-attention-profile) | The profile diagram feeds "Permitted behavioral signals" and feedback into the profile without saying this is **native-only**. Read alone, it suggests behavioural learning in the bot, which the policy gate forbids. | Add "native track only; the bot uses explicit settings and accepted suggestions". |
| E7 | [shared-intelligence S02](../architecture/shared-intelligence.md#s02--event-lifecycle-and-continuous-rescoring) | 9 lifecycle states; the bot uses a simpler 4-state cluster lifecycle (OPEN, ESCALATED, RESOLVED, CLOSED). | Note that the bot is a subset: Observed/Classified ≈ OPEN, Emerging/Significant/Critical ≈ ESCALATED, Cooling ≈ RESOLVED, Archived/Invalidated ≈ CLOSED. |
| E8 | [shared-intelligence S06](../architecture/shared-intelligence.md#s06--decision-and-delivery-policy) | Says the exact formula and thresholds are unvalidated. Correct, but there's no single place holding the *starting* values. | Point to [README §4](README.md#4-canonical-scoring-spec-policy_version--1) as the canonical starting spec (`policy_version = 1`). |
| E9 | [conversation-crosswalk.md](../review/conversation-crosswalk.md) | Maps chat2 → shared, chat3/chat5 → native. The new review shows chat2, 3 and 5 have no long lines that aren't also in chat1 or chat4, and that chat1:1290–4917 is mostly external-plane (bot-like) design even though later recaps call it native. | Add a pointer to [full-chat-review §1 and §7](../review/full-chat-review.md). |
| E10 | [docs/chatGPT/](../chatGPT/) | The raw exports contain the author's real name and personal context, in a **public** repository (also flagged in the crosswalk). None of the review/plan files contain personal names. | Decide: keep, move to a private repo, or redact before sharing the proposal. |
| E11 | [references §12](../library/references.md#12--open-research-gaps--next-library-expansion) | Lists the Discord interaction/REST review as open. The plan now depends on specific limits (3 s interaction ack, 15-min token, 100-character custom id, 25 select options, 50 req/s global). | Verify these against the pinned discord-api-docs revision (DIS-07) during M0. |
| E12 | [master-index.md](../report/master-index.md) | Counts check out (44 parts, 196 chapters). No issue. The page target conflict (700 vs 850–1,020) is already noted in the review. | — |

## 2. Plan files — issues found and fixed

| # | File | Problem | Fix |
|---|---|---|---|
| P1 | README §4.3 | Decision table: the ALWAYS row pointed to "step 7 quiet hours" (quiet hours was step 8); the order between base outcome and downgrades was ambiguous; ALWAYS could be downgraded by low model confidence. | Split into Part 1 (first match wins) and Part 2 (downgrades in order); defined "critical"; ALWAYS is exempt from the confidence floor; backfill downgrade added to the table. |
| P2 | README §4.2 | "S used as a floor/ceiling prior" was undefined, and the score could exceed 1. | `clamp01(...)`, plus a concrete rule: low-significance events are capped at 0.64 (never pushed) unless an ALWAYS rule matches. |
| P3 | Bot §6.7 | `R` = "max … plus channel level" could exceed 1. | `R = max(topicMatch, channelLevel)`. |
| P4 | Bot §4.2 | Asked for `Send Messages`, `Embed Links`, `Use Application Commands` without needing them. | Reduced to `View Channels` + `Read Message History`; explained why the rest isn't needed. |
| P5 | Bot F1 | "Ephemeral hint to the installer on install" is impossible: there's no interaction at install time. | No message on install; the install guide tells the admin to run `/admin setup`. |
| P6 | Bot (missing) | No behaviour defined when the Message Content intent is denied. | Added **F16 limited-capability mode**, check V-ING-10 link, acceptance gate 9, requirement R8. |
| P7 | Bot §9 (missing) | No interaction checks (3 s ack, token expiry, ephemeral, input limits). | Added **V-INT-01..05** and acceptance gate 10. |
| P8 | Bot §10.2 | P0 lane relied on facts (ALWAYS hit, urgency) not known at ingest time. | Defined lane selection from cheap pre-model facts after the journal insert. |
| P9 | Bot F8 | Called per-user feedback "anonymised evaluation data", which isn't true (rows hold a user id). | Tuning uses aggregate counts only; rows are deleted with the user's data. |
| P10 | Bot §7 | `dead_letter` was used in §11 but missing from the data model. | Added the table. |
| P11 | Bot §4.3 | Custom-id design ignored Discord's 100-character limit; no UI limits noted. | Compact encoding; select/action-row/modal limits listed. |
| P12 | Bot V-CFG-02 | Supported channel types incomplete (media channels, categories). | Explicit supported and unsupported types. |
| P13 | Bot V-RULE-03 | "Follow a person" sits close to the policy gate's "relationship" data. | Kept as an explicit user choice; guild can disable it; listed for Discord policy review. |
| P14 | Bot §14 (missing) | No traceability from requirements to tests (required by the references "release standard"). | Added **§14.1** requirement → flow → checks → tests table (R1–R11). |
| P15 | Bot / README (missing) | Experiments E01–E10 from the references weren't linked to milestones. | Mapping added in README §6 and native §13. |
| P16 | Bot (missing) | No guidance on demo data; earlier docs require synthetic data only. | "Demo data rule" added to §16. |
| P17 | Bot (missing) | No cost section. | Added **§17** cost inputs (no invented prices). |
| P18 | Bot §3 / §4.3 | Names didn't match the earlier ADR and command list. | Mapping tables added (see E3, E4). |
| P19 | README §4.3 | The `/attention notifications` delivery modes (Immediate / Important only / Digest only / Quiet) were never used by the decision table. Found while writing the M0 fixture. | Added step 14 and Part 3 (quiet mode); reason codes `DELIVERY_MODE_DEFERRED`, `QUIET_MODE_INBOX`. |
| P20 | README §4.2 | With `0.25·U + 0.20·A`, a critical production incident in the user's own area scored ≈ 0.77–0.80 and could never be pushed. Found by hand-computing the M0 golden cases. | `score = 0.35·R + 0.45·max(U, A) + 0.20·X`; selecting an event type in the profile counts as X = 0.6. |
| P21 | README §4.2 | Threshold comparisons on binary floats could differ between Java and Python at boundaries (e.g. 0.8625). | Decimal arithmetic, HALF_UP to 3 decimals before comparing; golden cases D022/D023 test the 0.85 boundary. |
| P22 | Bot V-RULE-01 | "Max 50 rules per member" conflicted with "max 100 keywords" when each keyword is a rule. Found while building M2. | One rule row per (kind, action) holding a list; limits are per list (see V-RULE-01). |
| P23 | Bot §3 | `audit_log` was owned by the `delivery` module, but M2 needs auditing long before delivery exists. | Separate small `audit` module (12th module); everything else unchanged. |
| P24 | Bot §4.1 | Caching only opted-in members needs enrollment data inside the Discord adapter (a module cycle). Not needed until permission checks in M4, because interaction payloads carry the member. | Deferred to M4; member cache stays `NONE` until then. |
| P25 | Bot §6.1, §10.2 | Priority lanes were planned for M3, but M3 has no work to prioritise yet (understanding and decisions start in M5). The journal itself is the durable hand-off. | Journal insert runs on the gateway thread as designed (one indexed insert, order-preserving per channel); lanes and the worker pool move to M5. |
| P26 | Bot F15 | Catch-up after downtime can recover new messages, but not edits or deletes made while the bot was offline (Discord sends no history of those). | Documented as a known limit; deleted messages missed this way still expire through the text TTL (V-PRIV-02). |
| P27 | Bot §12 | The content hash was planned as a plain hash, which could be brute-forced for short messages. | HMAC-SHA256 with a key derived from the content key; equal texts are still detectable for no-op edits. |
| P28 | Bot §6.6, V-AUTH-03 | JDA's `hasAccess` only checks View Channel; it does **not** check private-thread membership (verified in the JDA 6.7 bytecode). Relying on it would notify members about private threads they aren't in. | `JdaMemberAccess` adds the rule: private thread → thread member or Manage Threads, otherwise fail closed. |
| P29 | Bot §6.6 | A separate 5-minute permission cache was planned. JDA's entity cache is already kept current by Discord's gateway events (roles, overwrites, membership), so a second cache would only add staleness. | No extra cache; access is computed from JDA state on every check. Permission-change listeners are still needed for pending deliveries (M6). |
| P30 | Bot §6.5 | Event-type preferences can't create candidates in M4, because a message's type is only known after understanding (M5). Corpus baseline: recall 0.856, mostly missing meeting/incident/security messages. | Event-type candidates added in M5; corpus test floor raised then. |
| P31 | Bot §4.1, §6.5 | In-memory member and rule-index caches could drift from the database if data changes without an event (found by a test). | Both reload at least every 5 minutes and expose `clear()`; events still apply changes immediately. P24 (opted-in member cache) is now implemented. |
| P32 | README §4.3 | The score weights urgency heavily (right for pushes), so relevant-but-calm messages scored ≤ 0.55 and were **suppressed entirely**, e.g. a decision in the PM's own channel (0.445). Corpus: only 46% of need-to-know reached. | **Policy v2 relevance floors** (Part 1b): explicit match → at least INBOX; strong match + followed event type → at least DIGEST; never a push, never chatter. 6 new golden cases; all 33 old cases unchanged. Corpus reach 0.924, push precision 10/10. |
| P33 | Bot §10.3 | Rule-based understanding baseline (E01) on the 40 golden cases: type 35, topics 35, urgency 31, actionability 26. Gaps: "raid/scam", "could someone", "fails/blocker", "new server rule". | Not tuned on the evaluation set (would inflate scores). Next: write separate development cases, tune lexicons on those, re-measure on the golden set. |
| P34 | Bot §6.8 | Postgres LISTEN/NOTIFY was planned to wake the dispatcher. With one bot process, an in-process wake after commit is equivalent and simpler. | After-commit wake + 1 s safety poll; LISTEN/NOTIFY only if the bot is scaled to several instances (V2). |
| P35 | Bot §11 | A crash after Discord accepts a DM but before the outbox row is marked SENT re-sends that DM on restart. | Documented at-least-once delivery; the idempotency key still prevents duplicate *queuing*. |
| P36 | Bot F5/F6, F8 | M5 processes new messages only; edits/deletes after a decision, feedback buttons, digests and `/inbox` are M6. Deleted sources are still never sent (checked at send time). | M6 scope. |
| P37 | Corpus tests | Replay compresses five days into seconds, so clusters, cooldowns and hourly caps turn most pushes into digests (only 10 pushes). Quality is therefore also reported as "push-worthy before throttling" (1.8%). | For experiment E05, add a replay clock so time-based rules see the corpus timestamps. |

## 3. Still open (needs a decision or outside information)

1. Which command names and module names to keep (E3, E4).
2. Whether TypeSafe Jev exists and is usable; until confirmed, the plan stays rule-only.
3. Whether Discord's policy allows "follow a person" rules in a bot (P13). Ask Discord during M0.
4. What to do with the raw exports in the public repo (E10).
