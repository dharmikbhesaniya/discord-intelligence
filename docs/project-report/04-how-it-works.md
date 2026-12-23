# 4. How it works

## 4.1 Technology

| Part | Choice |
|---|---|
| Language and runtime | Java 21 (virtual threads) |
| Framework | Spring Boot 4.2, Spring Modulith 2.2 (enforced module boundaries) |
| Web UI | React 19 + TypeScript + Vite (`bot/web-ui/`), bundled into `src/main/resources/static/` |
| Discord library | JDA 6.7 (gateway WebSocket + REST) |
| Database | PostgreSQL 17, schema managed by Flyway (migrations V1–V19) |
| Data access | Spring Data JPA (Hibernate 7.4): one `@Entity` and one Spring Data repository per table, in the module that owns the table; Hibernate validates the entities against the Flyway schema at start-up (`ddl-auto: validate`) and never changes it |
| Metrics | Micrometer + Prometheus |
| Tests | JUnit 5, AssertJ, Testcontainers (real PostgreSQL), ArchUnit/Modulith checks |
| Packaging | Distroless container (non-root), Docker Compose |
| Optional AI | **Decisions:** TypeSafe Jev over its REST API (`jev-1.16.0`; typed questions: choice, score, yes/no) — second opinion, match by meaning, close calls (P69). **Writing:** Claude via the Anthropic Java SDK 3.16 (`claude-haiku-5-5`) or ChatGPT via OpenAI's Chat Completions API over the JDK HTTP client (`gpt-6-luna`), strict JSON output — rule drafts and summaries only (P68, P69) |

The bot connects **outbound** to Discord's gateway; the Discord side needs no public URL. Two HTTP ports: **8080** serves the web dashboard and its REST API (public when the dashboard is offered; put HTTPS in front), and **8081** serves health and metrics only (keep it private).

## 4.2 Modules

One application, split into modules with checked boundaries (`ModularityTests`):

| Module | Responsibility |
|---|---|
| `discordadapter` | JDA connection, intents, command and button routing, health, fail-fast startup |
| `guild` | install/remove, server policy (`/admin setup`, `/admin status`, `/admin share`), channel scope, sharing rules |
| `enrollment` | opt-in, pause, forget, delivery settings (`/attention …`) |
| `profile` | members' explicit settings, own rules, server topics |
| `rules` | `/attention rules`, *Alert me like this*, *Describe in words*, `/admin topics` |
| `events` | message journal: ingestion checks, encryption, edits/deletes, purge, catch-up, *Track this* |
| `authorization` | "can this member open this channel now?" from Discord's live permissions |
| `candidates` | compiled per-server rule index and candidate selection |
| `text` | shared tokenizer and whole-word phrase matcher |
| `understanding` | rule-based classifier; optional AI behind one gate (`ModelGate`: per-server budget per job, circuit breaker per provider, daily ceilings per job): Jev as the decision model (`JevModel`, via `Understanding`) and the writer (`AiAssist` with `AnthropicGateway` or `OpenAiGateway`) |
| `attention` | decision table (from the policy contract), clusters, processing lanes |
| `delivery` | outbox, dispatcher, DM composer and sender |
| `inbox` | digest, inbox, explanations, feedback |
| `audit` | audit log (ids and counts only) |
| `web` | Discord OAuth2 login, signed session cookies, REST API (`AuthController`, `DashboardController`), SPA forwarding, and JDA permission directory |

### 4.2a Code organisation (2026-12-23 refactor)

- **Backend:** package by feature (the modules above). Inside a module, a large service is split by responsibility, e.g.:
  - `web`: `MemberDashboardService` (server list, workspace, opt-in), `MemberSettingsService` (settings, rules, snoozes), `MemberInboxService` (inbox pages, follow-ups, reminders, feedback), `MemberChecks` (the member-and-opted-in check), `MemberViews` (static DTO mapping and parsing);
  - `enrollment`: `AttentionCommands` (handlers) and `AttentionViews` (text, menus, forms);
  - `profile`: `ProfileService` and `ProfileTimingService` (DEV-28 snoozes and temporary interests).
- **Shared helpers:** `text.SafeText` (no pings, no masked links, quoting) for every text shown in Discord; `DecisionQueries.recentUpTo` for cross-server scans; `GuildPolicy.Sources.toggle`.
- **Web UI (`bot/web-ui/src`):**
  - `features/member/`, `features/admin/`: one file per tab plus a state hook (`useMemberWorkspace`, `useAdminWorkspace`) that keeps unsaved edits when you switch tabs;
  - `features/inbox/`, `features/followups/`;
  - `shared/`: tab button, option card, channel label, unavailable banner, inbox item parts, `toggle()`;
  - `api/` and `types/`: split by area (account, member, admin, common), with an `index.ts` re-export;
  - `styles/`: base, controls, components.
- **Tests:** `TestData.reset` and `TestMessages.live` for the common setup; large classes share an abstract `*TestSupport` base (`WebTestSupport`, `AiTestSupport`) so Spring reuses one context.
- **Size rule:** every main Java file is under 500 lines; the largest UI file is 316 lines.
- **Layers inside a module (2026-12-23, JPA):**
  - `*Entity`: one per table, package-private, never leaves its module;
  - `*Repository`: Spring Data interfaces;
  - services: only rules, checks, events and audit; they map entities to the module's public records (`GuildPolicy`, `Enrollment`, `DecisionView`…);
  - DTOs: web only, split into `CommonDtos`, `MemberDtos`, `InboxDtos` and `AdminDtos`.
  20 entities, 20 repositories, 135 queries: 66 JPQL or derived, 69 native SQL where PostgreSQL features are needed (`on conflict` upserts, `for update skip locked` claims, `returning`, jsonb and array operators, interval arithmetic). A module reads another module's table only through a native read in its own repository, never through that module's entity.
- **Shared pieces:**
  - repeated query parts are named constants joined inside `@Query` (`EventClusterRepository.CLUSTER_COLUMNS`, `CONVERSATION_WHERE`, `IN_THREAD`, `IN_CHANNEL`; `DeliveryOutboxRepository.CLAIM_RETURNING`). Java builds these at compile time, so they are still fixed text;
  - the host's AI settings are read once in `guild.AiConfig` (Discord admin, web admin, runtime info);
  - the demo IDs are in `authorization.DemoIds`;
  - tests share `TestMessages.OUTAGE` and `WebTestSupport.send(...)`.
- **SQL injection:** every query is a constant (an annotation string or a derived method name), and every value is a bound named parameter. `SqlSafetyTests` fails the build if main code uses `JdbcClient`, `JdbcTemplate`, JDBC statements or `createQuery`/`createNativeQuery`, or puts SpEL in a `@Query`. The two statements that used to build SQL text are now fixed: the policy update sets entity fields, and the cluster scope is fixed query variants.

## 4.3 Pipeline: from message to DM

```
Discord gateway event
  → events: ingestion checks (bot? system? server on? channel in scope? bot can see it?)
          → journal row (encrypted text if anyone in the server opted in)
  → attention (urgent or normal lane, virtual threads; a sweeper picks up anything missed)
      → understanding: kind, topics, urgency, actionability, confidence (rules) and, in ONE Jev call only if allowed:
                       the second opinion when the rules are unsure + yes/no per followed topic / own kind (meaning match)
      → cluster: replies/threads join their incident, cross-posts join the first copy, else same channel+kind in a
                 time window; crowd confirmation (3 people in the conversation) → confirmed incident; resolution, reopening
      → candidates: members whose own settings match → minus muted/ignored/never → access check #1
      → decision per candidate (score + rules) → stored with reasons
      → urgent DM → outbox row (same transaction)
      → close calls (Jev, only if allowed): members within ±0.05 of the DM line wait as DIGEST; after commit one Jev
                    call, then a short second transaction re-decides them with Jev's answer (DM or digest)
  → delivery dispatcher (woken after commit, 1 s safety poll)
      → send-time checks (deleted? resolved? still opted in? access check #2 / share still valid?)
      → writer's one-line summary for a long message (only if allowed; written once per message; never for shared alerts)
      → rate limits (30/s, 1 per member per 5 s) → combine member's other queued items
      → Discord DM → SENT (or retry / cancel / dead)
  → inbox / digest / why: access check #3 when read
```

Decisions take a few milliseconds (p95 5 ms). Delivery is decoupled through a **transactional outbox**, so a crash never loses a decided DM. At worst one DM is sent twice.

## 4.4 Scoring contract

The policy lives in a language-neutral file (`bot/contracts/policy/policy-v1.json`, policy version 2):
- **Weights:** relevance 0.35, max(urgency, actionability) 0.45, explicit 0.20.
- **Thresholds:** DM ≥ 0.85, digest ≥ 0.65, inbox ≥ 0.45; minimum confidence for a DM 0.7.
- **Chatter cap:** significance ≤ 0.2 caps the score at 0.64.
- **Critical:** INCIDENT or SECURITY_ALERT with urgency ≥ 0.9.
- **Time limits:** cooldown 15 min; catch-up limit 15 min; default hourly cap 6.
- **Relevance (R):** mention 1.0; topic, keyword, role mention, important channel or own *important* rule 0.8; *notify right away* rule 1.0; @everyone 0.3. A critical event in a followed kind gives 0.8.
- **Explicit (X):** always keyword or *notify* rule 1.0; keyword or *important* rule 0.8; followed kind or important channel 0.6.

51 golden decision cases are reproduced exactly by the Java decision table **and** by an independent Python implementation (`check_contracts.py`). This proves the spec, the cases and the code agree.

## 4.5 Data model (PostgreSQL)

| Table | Holds |
|---|---|
| `guild`, `guild_policy` | installed servers; settings (intelligence, DMs, retention, channel scope, private channels, AI) with a version for safe concurrent edits |
| `guild_channel_policy` | selected (INCLUDE) or skipped (EXCLUDE) channels |
| `guild_topic` | server-defined topics and their words |
| `guild_alert_share` | admin-approved sharing: channel → role |
| `member_enrollment` | opt-in status, delivery mode, digest time, time zone, quiet hours, hourly cap, DM availability |
| `attention_rule` | members' settings as explicit rules (topics, keywords, channels, kinds) and own rules (kind COMPOSITE); members' own message kinds (kind CUSTOM_KIND, V9) |
| `source_event` | message journal: one row per revision, encrypted text with expiry |
| `event_cluster` | incidents grouped over time, resolved state |
| `decision` | one per member per message revision: outcome, score, components, reason codes |
| `delivery_outbox` | DMs to send: status, attempts, kind (DM, UPDATE, SHARED), combined-into link |
| `feedback` | Useful / Not useful with reason, whether a suggestion was applied |
| `dead_letter` | failures that exhausted retries |
| `audit_log` | admin and member actions, ids and counts only |

## 4.6 Understanding (rules)

- **Lexicons** (`bot/contracts/lexicon/`): cue phrases per kind of message, with urgency and actionability priors and negative cues; urgency terms and dampeners; topic terms.
- **Tokenizer:** lowercase, split on non-letters, light plural folding, matched identically on messages and rules.
- **Tuning:** rules were tuned on a separate development set (106 labelled messages) and measured on a held-out golden set (40) that was never used for tuning.
- **Context rules** (`lexicon/context.json`, P66): negation masking over a 3-word window; severity markers (SEV-1, P0); caps for past events, plans and hypotheticals, planned maintenance and chatter; jokes without hard evidence become chatter; instruction-like text is capped at 0.2; incident questions are *suspected* (MEDIUM) until confirmed.
- **Challenge set** (`contracts/challenge/`, 60 cases): tricky phrasings labelled *before* tuning, in three splits: *tune*, *holdout* (looked at only once, after tuning), and a fresh *holdout2* written later to measure the final rules honestly.

## 4.6b AI help: Jev decides, the writer writes (P68, P69)

Rules first, AI second, and only where the rules are unsure. Every AI call goes through one gate (`ModelGate`): a budget per server and job (60/min by default), a circuit breaker per provider (opens when half of the last 20 calls failed; probes again after 30 s), and a daily ceiling per job across all servers (Jev understanding 3000, Jev close calls 1000, writer 300; reset 00:00 UTC). Any problem (timeout, rate limit, refusal, cut-off or invalid answer, breaker open, over budget or ceiling) means *no AI answer* and the rules continue unchanged. Tokens used are counted per provider from each response (`attention.model.tokens`).

| Step | Who | AI part | Input sent | Output, checked before use | Effect |
|---|---|---|---|---|---|
| Understanding (call A) | Jev | second opinion when rule confidence < 0.7 | redacted text | kind from the allowed list; urgency and actionability 0–3; confidence 0–1 | replaces kind/urgency/actionability; topics stay rule-based; an incident the rules were fairly sure of stays one (V-AI-06) |
| Understanding (same call A) | Jev | meaning match for 20+ character messages that aren't chatter | the same text + one yes/no question per followed interest (topic id or own-kind name, up to 6 example words; at most 40, most-followed first) | yes-probability 0–1 per interest; ≥ 0.8 counts; at most 5, highest first | reason `MEANING:<label>` for followers not already matched by words; relevance 0.7, explicit 0 |
| Decision (call B) | Jev | close call for members whose score is within ±0.05 of 0.85 and whose outcome the answer could change | the same text + one yes/no per distinct "why" label (≤ 5), e.g. *the word “design review”* | "needs attention now" probability; ≥ 0.8 → nudge up, ≤ 0.2 → nudge down | the table re-runs with the nudge after the base outcome and before quiet hours, cooldown, hourly cap, confidence and delivery mode; never down for an outage, a direct mention or an always-notify rule |
| *Describe in words* | writer | rule draft (`AiAssist.draftRule`, 10 s) | redacted description (channel mentions as `#name`), topic ids with sample words, kinds, visible channel names | phrases (lowercased, 2–64 chars, ≤ 10), topics/kinds/channels the member can choose, action from NOTIFY / IMPORTANT / NEVER | draft shown for review; rule-based draft if unusable |
| Delivery and digest | writer | summary (`AiAssist.summarize`) for 200+ character messages | redacted text | one line: links, mentions, Discord tags and markdown removed, ≤ 200 characters | "✨ In short (AI): …" in the DM; replaces the cut-off text in the digest |

**No AI for:** backfill (caught-up) messages, deletes, servers without consent; no close call for shared alerts, overflow, or members already told about an earlier version.

**Why a meaning match can't interrupt on its own:** with relevance 0.7 and explicit 0 the highest possible score is 0.35 × 0.7 + 0.45 × 1.0 = 0.695, below the close-call band (0.80–0.90) and the 0.85 needed for a DM. It reaches the digest only when the message itself is urgent (max(U, A) ≥ 0.9) and otherwise lands in the inbox (relevance floor). Access checks, mutes, ignored channels and *never* rules run after matching, exactly as for word matches.

**Close calls, step by step:** (1) the decision transaction runs for everyone; a close-call member's row is written as DIGEST with reason `AI_CLOSE_CALL_PENDING` and no DM is queued; the transaction commits, so every other member's DM goes out at once; (2) outside any transaction, one Jev call; (3) a short transaction re-reads cooldown and hourly cap, re-runs the table with the nudge, updates the row (outcome, score, reasons, `AI_now` in the components) and queues the DM if the outcome is IMMEDIATE. No answer → the table's own outcome. If an edit or delete arrived meanwhile, the held member stays in the digest (the new revision decides on its own). If the bot stops between (1) and (3), the member keeps the digest item: never lost. The digest reads `outcome = 'DIGEST'` when it is built, so an upgraded row isn't listed twice.

**Requests to Jev:** `POST /v1/systemone`, state `{"message": <redacted text>}`, questions keyed `event_type`, `urgency`, `actionability`, `interest_<n>`, `now_<n>`; each question says to treat the message as data. A part with an invalid answer is dropped without discarding the rest; a response with nothing usable counts as a failure.

**Requests to the writer:** Claude — instructions in a cached system block, the message inside `<message>` tags and treated as data, structured output (JSON schema), effort `low`, thinking off for Haiku, no SDK retries. ChatGPT — `POST /v1/chat/completions`, instructions as a `developer` message, `response_format` `json_schema` with `strict: true`, `max_completion_tokens`, `reasoning_effort: none` (configurable), no temperature, no retries; `length`, `content_filter` or a refusal mean no answer.

## 4.7 Configuration

| Setting (environment variable) | Default | Meaning |
|---|---|---|
| `DISCORD_BOT_TOKEN` | — | required unless `ATTENTION_DISCORD_ENABLED=false` |
| `CONTENT_KEY` | — | required; 32 random bytes, base64; keep stable |
| `ATTENTION_MESSAGE_CONTENT_INTENT` | true | false = limited mode |
| `ATTENTION_INGEST_ALLOWEDWEBHOOKIDS` | empty | webhooks treated like members |
| `TYPESAFE_API_KEY`, `ATTENTION_JEV_MODEL` | —, jev-1.16.0 | Jev, the decision model (P69); admins still opt in per server |
| `ATTENTION_DECISION_MODEL` | auto | `auto` = Jev when its key is set; `none` = rules decide alone |
| `ATTENTION_WRITER_MODEL` | auto | `auto` = Claude if `ANTHROPIC_API_KEY`, else ChatGPT if `OPENAI_API_KEY`; `claude`, `openai`, `none` |
| `ANTHROPIC_API_KEY`, `ATTENTION_CLAUDE_MODEL` | —, claude-haiku-5-5 | writer option 1 |
| `OPENAI_API_KEY`, `ATTENTION_OPENAI_MODEL`, `ATTENTION_OPENAI_REASONING_EFFORT` | —, gpt-6-luna, none | writer option 2 |
| `ATTENTION_JEV_DAILY_LIMIT`, `ATTENTION_CLOSE_CALL_DAILY_LIMIT`, `ATTENTION_WRITER_DAILY_LIMIT` | 3000, 1000, 300 | daily call ceilings across all servers |
| `ATTENTION_AI_CLOSE_CALL_BAND` | 0.05 | close-call band around the DM line |
| `ATTENTION_AI_MEANING_MATCH`, `ATTENTION_AI_CLOSE_CALLS`, `ATTENTION_AI_RULE_DRAFTS`, `ATTENTION_AI_SUMMARIES` | true | switch single AI jobs off |
| `DISCORD_CLIENT_ID`, `DISCORD_CLIENT_SECRET`, `WEB_REDIRECT_URI` | — | Discord OAuth2 web login settings (`WEB_DEV_LOGIN_ENABLED` for local testing, `WEB_SECURE_COOKIES` for HTTPS) |
| `MANAGEMENT_PORT` | 8081 | port for health and metrics (private) |
| `WEB_DEV_LOGIN_ENABLED` | false | local dev sign-in; refused at startup unless Discord is disabled |
| `WEB_SECURE_COOKIES`, `WEB_SESSION_TTL_HOURS` | false, 168 | cookie `Secure` flag (true behind HTTPS); web session lifetime |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | local | PostgreSQL |
| delivery: global per second / per member seconds / attempts / concurrency | 30 / 5 / 5 / 8 | dispatcher limits |
| model: timeout / min rule confidence / calls per minute per server and feature | 3 s (`ATTENTION_MODEL_TIMEOUT`) / 0.7 / 60 (`ATTENTION_MODEL_CALLS_PER_MINUTE`); drafts wait up to 10 s | AI limits |

## DEV-01 implementation note (development branch)
The dispatcher re-reads the journal revision and outbox/cluster state, re-applies guild scope and recipient eligibility after enrichment, then refreshes the primary and combined messages before composing. The digest prepares summaries separately from the final recipient-visible list and validates that its source text has not changed before reuse. Source privacy comes from JDA's current channel/thread cache, with unknown treated as private for skip-private mode. Historical inbox semantics are unchanged. No infrastructure changes.

## DEV-02 implementation note
MessageMapper privacy classification checks the ThreadChannel's own public/private flag first, then the parent permission; parent ID remains the source-policy key. This avoids interpreting private threads as public solely from their parent. Backfill remains limited to its previous channels; no additional source coverage introduced.

## DEV-03 implementation note
`ClusterService.assign` builds a `Scope` for the incoming message: the same channel and the public threads started from its messages (a thread whose id is a journaled message in that channel, which Discord only allows for public threads), or, for any other thread, that thread alone. The cluster root, the reporter set and the "reporters before" count are all read within that scope, so `AttentionEngine.confirmedSignals` and the root text appended for matching never come from another channel or a private thread. Cluster membership itself is unchanged: cross-posts still share one cluster, so a member still gets one DM per event. Cross-guild joins were already impossible (every cluster query filters by guild, and the fingerprint includes the guild id).

## DEV-04 implementation note
`candidates.SharedAlerts.safeReasons` defines what a shared decision may name: decision codes, `SHARED_ALERT`, `TOPIC` and `EVENT_TYPE`; every other match code becomes one `OWN_SETTINGS`. It is applied where a shared decision is written (`AttentionEngine`, so the database never holds more), and again where reasons are shown (`DmComposer.composeShared`, `Explanations.explain`, `FeedbackService.suggest`) so rows written before the change are safe too. It lives in the candidates module because `attention` already depends on `delivery` (a helper in `attention` would make a cycle). Sharing is skipped for a message in a thread unless `MemberAccess.threadPublic` confirms the thread is public. `InboxService.explainable` re-checks `GuildService.shareRoles` against the member's current roles for shared decisions.

## DEV-05 implementation note
`WebSessionService` issues a 32-byte random token (base64url) as the `ATTN_SESSION` cookie and stores the session in `web_session` (Flyway V10) under the token's SHA-256 hash: user id, name, avatar, dev flag, the OAuth server list (jsonb, replacing an in-memory cache that was shared by all of a user's sessions and lost on restart) and `expires_at`. `resolve` reads the row only while `expires_at > now()`; sign-out deletes it; an hourly job removes expired rows. The OAuth `state` cookie is still HMAC-signed with `ComponentSigner`; the CSRF header check is unchanged. Authorization stays per request (`WebAccessGuard`: live membership and Manage Server).

## DEV-06 implementation note
`Redactor.redact` runs, in order: private-key blocks; links → `[link: host]`; Discord mentions → `@member`/`@role`/`#channel`; bearer tokens; secrets (now also `sk_/pk_/rk_` keys, `github_pat_`, `AIza…`, and `password/secret/token/api key` values even with a prefix such as `access_token=`); emails; phone shapes (`+` international, 3-3-4 local, 10+ digits — not dates or times); typed handles → `@member` (keeping `@everyone`/`@here`). `clip` (labels and hints for Jev) uses the same rules, which also fixes plain "@name" in labels (R18). `AiAssist.summarize(guild, message, text)`: the cache key adds the message id; an entry expires after the server's content TTL (0 = not cached) and is removed on `MessageDeleted` and `GuildPurged`.

## DEV-08 implementation note
`ClusterService.resolves(text)`: drop quoted lines; if `STILL_BROKEN` matches anywhere (still down/failing/seeing…, down again, not working, didn't work, rollback/fix/restart failed) → no; else split into sentences (and at "but"/"however"); a sentence resolves when it is not a question (ends with "?" or starts with is/are/has/did/…), contains a resolution term (now also "no longer down", "all good"), has no negation in the 3 words before it, and no hedge/plan/condition word anywhere before it in the sentence (will, should, might, could, hopefully, once, if, when, until, thought, maybe, trying, soon, tomorrow, needs…). `assign`: a RESOLVED cluster reopens only if the new message is itself an incident or security alert (`severe`).

## DEV-09 implementation note
Flyway **V11** adds `event_cluster.entities` (specific names seen, ≤ 40), `deniers` and `resolved_at`. `ClusterService.entities(text)`: lower-case words of 3+ letters minus a `GENERIC` list (incident vocabulary, stop words, weak nouns such as api/service/production/customers). For incidents and security alerts the fingerprint lookup (same guild/channel/thread/kind, 60 min) became `sameIncident`: the most recent cluster that shares a name, or where either side names nothing; otherwise a new cluster. An `EDIT` joins its previous revision's cluster. A resolved cluster reopens only if the message is severe, not an edit, and posted after `resolved_at`; otherwise it stays RESOLVED with no escalation. `denies(text)` adds the author to `deniers`; reporter counts exclude deniers and a denial never confirms. Cluster states are still OPEN/ESCALATED/RESOLVED (no separate suspected/confirmed/reopened states).

## DEV-10 implementation note
`text.FactExtractor.extract(text)` → `text.MessageFacts` (in the open `text` module, so delivery and inbox can use it). A time phrase is a run of day parts (today, Friday, next week, EOD, 2026-12-24, 24 Dec…), clock parts (5pm, 17:00, at 5, noon) and upper-case time-zone codes (IST, UTC…), kept as written. Patterns: moved/rescheduled … from X to Y; postponed/delayed to X; cancelled/called off; deadline/due/by/before/until + time; a meeting word followed by a time; "X owns", "owner:", "assigned to"; "action item:/todo:/task:". Notes come from what the stated times lack. `DmComposer.compose` adds `MessageFacts.line()` after the quote (`composeShared` never); `InboxService.explain` adds it only when `visibleItem` finds the message for that member, and the Discord **Why?** button and `/attention why` now go through it. Text is made safe (no pings, no link syntax).

## DEV-11 implementation note
`profile.KindPresets.ALL` (12 presets: key, name, words). `ProfileService.addPresetKind(guild, user, key)` calls `addCustomKind` with the preset's name and words, so the same checks apply (built-in name clash, duplicates, 10 kinds, 20 words). Discord: `/attention events` gets a 4th row, a multi-select "Add a ready-made kind…" listing presets not yet added (total stays within Discord's 5 rows); web: `kindPresets` in the member workspace and `POST /api/servers/{g}/member/custom-kinds/presets/{key}`. Classifier: SECURITY_ALERT negative cues gained training phrases (workshop on, training on, webinar on, phishing/security education, security training/awareness, awareness training) in `contracts/lexicon/event-types.json`; golden, development and challenge accuracy unchanged.

## DEV-12 implementation note
`SignalClassifier.prepare(text)` runs first in `classify`: NFKC normalisation; URLs removed; fenced and inline code and `>` quoted lines removed **only if** other text remains (a message that is only a code block, such as a monitoring alert, is still read); then `context.json` `aliases` (longest first, whole words, case-insensitive) and `postposition_negators` ("X nathi/nahi" → "not X"). New data: `aliases` and `postposition_negators` in `contracts/lexicon/context.json`; Hindi/Gujarati past markers; INCIDENT cues "still down", "down again", "errors climbing" and "<prod/production/database/db/server(s)/site/website/api/app/service/checkout> down" in `event-types.json`. Topic and keyword matching (candidates) is unchanged and already whole-word.

## DEV-13 implementation note
`contracts/golden/decision-cases.json` grew from 39 to 51 cases (D040…D051), reproduced by `GoldenDecisionTests` (Java) and `tools/check_contracts.py` (Python). Mutation check: with the inbox threshold compared with `>` and rounding `DOWN`, 14 cases fail, including D041 (the only one guarding the inbox edge) and D044 (half-up at the DM edge). `CandidateEngineTests.muteAndIgnoreBeatAnAlwaysKeywordUntilBothAreRemoved_DEV13` pins the exclusion order before scoring. The global policy (v2) is unchanged.

## DEV-14 implementation note
`ProfileService.addRule` refuses a rule equal to an existing one (case-insensitive words, all/any, topics, kinds, channels, action). `ProfileService.conflicts(guild, user, rule, channelIds)` returns warnings: two rules **overlap** when they share a specific part and no part is set on both but different; a warning is given only when one side is *never* and the other isn't; plus muted topics / ignored channels against a rule that wants alerts, and always-notify keywords against a *never* rule. Discord: the *Describe in words* draft and both save paths append the warnings (`RulesCommands.withWarnings`); web: `CustomRuleDto.warnings` on propose and save, shown as a warning notice. Channel access is checked at save time (unchanged).

## DEV-15 implementation note
Flyway **V12**: `feedback.reason` accepts `WRONG_CLASSIFICATION`; new column `feedback.undo` (jsonb). Each `FeedbackService.Suggestion` carries its reverse as data (`MUTE_TOPIC` + whether it was watched, `UNWATCH_KEYWORD`, `UNFOLLOW_KIND`, `UNIMPORTANT_CHANNEL`, `LOWER_CAP` + previous limit); `apply` stores it; `undo(decision)` applies the reverse to the member's **current** settings (so later edits survive), clears it, sets `suggestion_applied = false` and audits `FEEDBACK_SUGGESTION_UNDONE`. Discord: the *Done* reply has a signed **Undo** button; web: `POST /api/servers/{g}/member/inbox/{d}/undo-feedback` and an **Undo** button next to the applied change.

## DEV-16 implementation note
`DecisionTable.closeCall` returns false for a critical alert. `AttentionEngine.scheduleCloseCalls` runs `settleCloseCalls` on a bounded pool (`attention.pipeline.close-call-threads`, default 2; `close-call-queue`, default 200); when the queue is full the held members are settled at once with the rules' outcome (no Jev; metric `attention.model.close_calls.skipped`); errors are logged and leave the rules' outcome to the digest. `DecisionQueries.pendingDigest` skips items held (`AI_CLOSE_CALL_PENDING`) for less than 2 minutes; older ones are ordinary digest items (fallback for a failed or lost settle). The settle update requires `digested_at is null`, so an item already in a digest can't also become a DM. Tests run close calls inline (`close-call-threads=0` in `IntegrationTest`); `CloseCallWorkerTests` runs them on a worker.

## DEV-17 implementation note
`understanding.ProviderHealth` (WORKING / KEY_REJECTED / UNREACHABLE + a short detail, never a key). `DecisionModel.check` / `WriterGateway.check` (defaults: working): `JevModel` posts one noul question ("Is this message a health check?"), 401/403 → rejected; `OpenAiGateway` and `AnthropicGateway` GET `/v1/models` (free). `understanding.AiHealth` runs the checks on a virtual thread after startup and every 6 h, logs one line, and implements `guild.AiStatusSource` (an interface owned by the guild module so `AdminCommands` and `web.AdminDashboardService` can show it without depending on understanding). `Understanding.decisionsAvailable` and `AiAssist.available` also require `jevUsable()` / `writerUsable()` (false only after KEY_REJECTED).

## DEV-18 implementation note
Flyway **V13**: `model_daily_usage(day, quota, guild_id, used)`, primary key (day, quota, guild_id); `guild_id = 0` is the count across all servers. `understanding.DailyUsage.take` raises the server's row and then the shared row, each with one `insert … on conflict do update … where used < limit` (so two bot instances can't both pass). If the shared row is full, the server's unit is given back. Results: `OK`, `SERVER_DAILY_LIMIT` (server share = ceil(limit × `per-server-share`), at least 1) or `DAILY_LIMIT`. `ModelGate.call` order: per-minute budget, then the daily unit, then a per-provider `Semaphore(max-concurrent).tryAcquire()` (fails → `BUSY`, unit given back), then the breaker (refused → `BREAKER_OPEN`, unit given back), then the call. The `attention.model.calls` metric has the new results `SERVER_DAILY_LIMIT` and `BUSY`. `ModelProperties.Governance(summaryTimeout 6s, perServerShare 0.5, maxConcurrent 4)` is validated at startup (share in (0, 1], concurrency ≥ 1, timeout > 0). `AiAssist.summarize` passes `summaryTimeout`; rule drafts keep `claude.draft-timeout` (10 s), and Jev keeps `timeout` (3 s).

## DEV-19 implementation note
`CandidateEngine`: `CAP = 200` is now the batch size and `MAX_RECIPIENTS = 1000` the ceiling. `selected` holds up to 1000 strongest-first, and `overflow` the rest (inbox only, `CANDIDATE_OVERFLOW`). `CandidateEngine.batch(i) = i / 200`. `AttentionEngine` decides each selected member normally. For batch k > 0 an `IMMEDIATE` outcome gets reason `CANDIDATE_BATCH:k+1`, and `DeliveryService.enqueue(…, delay)` sets `next_attempt_at = now() + k × 1 min` (`BATCH_GAP`), so the dispatcher (30/s global, 5 s per member) only claims it then. The send-time checks (deleted, edited, resolved, access, quiet) run when it is sent. Close calls (Jev) are judged only for the first batch; later batches get the rules' outcome. No schema change. Metrics: `attention.candidates.deferred`, `attention.candidates.overflow`.

## DEV-20 implementation note
`DmSender.MAX_CHARS = 2000`. `DmComposer.compose` falls back to a plain quote (brackets replaced) when the per-line links would pass the limit, and hard-cuts as a last resort. `DmComposer.combine` returns `Combined(text, included)`: it adds companion lines in order while they fit (header included). `Dispatcher` releases the companions that didn't fit back to `PENDING` before sending, so only the included ones are marked `SENT` / `combined_into`. `DigestService.compose(guild, lines)` builds one message: up to `MAX_LINES` (15) lines that fit, keeping room for the *…and N more* line. Every pending item is still marked digested (it stays in the inbox, as before). `runDue` catches a failure per member. A `Fatal` result skips today's digest instead of retrying. `InboxService.line` replaces `[ ]` and neutralises `@`. `JdaDmSender` builds the message inside its `try`, and JDA's `IllegalArgumentException` (content refused before sending) becomes `Fatal("INVALID_MESSAGE")`. The test `FakeDmSender` throws for content over 2,000 characters, as JDA does.

## DEV-21 implementation note
`AttentionEngine.process` stops at once for a `CREATE`/`EDIT` revision whose text is `null`: it calls `markProcessed(eventId, null, null)`, counts `attention.pipeline.no_text` and returns 0, with no understanding call, cluster or decision. Live `MessageJournaled` events carry the normalised text (never `null`; an empty message is `""`), so only revisions read back from the journal without stored text are affected: metadata-only rows (`IngestGate.Verdict.METADATA_ONLY`), expired text, or a server that keeps no text, when the sweeper reads it. The other lifecycle rules are unchanged: duplicates are ignored by `on conflict (message_id, revision)`, older edits are skipped by `edited_at`, unchanged edits by `content_hash`, edits cancel superseded DMs, the dispatcher re-checks `isCurrentRevision` and `isDeleted`, and a bulk delete is a delete per message.

## DEV-22 implementation note
`Dispatcher.sendable` (the check just before sending) now also calls `heldBackByMode(claim, mode)` after the quiet-mode check. For `IMPORTANT_ONLY` it holds back unless the item is critical or forced; for `DIGEST_ONLY` it holds back unless critical. Critical means `components.event_type` ∈ {INCIDENT, SECURITY_ALERT} and `components.U` ≥ 0.9, as in the decision table; forced means an `ALWAYS_KEYWORD` or `CUSTOM_NOTIFY` reason. A held-back DM: `decision.outcome` `IMMEDIATE` → `DIGEST` with reason `DELIVERY_MODE_DEFERRED` (so `pendingDigest` picks it up), and the outbox row is finished `CANCELLED / MOVED_TO_DIGEST`. Companions of a combined DM go through the same check. The other send-time checks are unchanged (order): deleted, superseded, resolved, server policy and DM allowed, channel scope, opted in, quiet mode, then **mode (new)**, DMs closed, sharing, access.

## DEV-23 implementation note
`DeliveryService.status(decisionId)` returns the newest outbox row's `DeliveryStatus(status, lastError, combined)`. `InboxService.explain` passes it to `Explanations.explain(d, delivery)`, which is still pure; the one method serves the DM button, `/attention why` and the web inbox. `Explanations.headline` maps an `IMMEDIATE` decision's delivery: `SENT` (combined or not), `PENDING`/`SENDING`, `CANCELLED` + `NOT_SENT[last_error]`, `FAILED_DM_CLOSED`, `DEAD`. For a non-`IMMEDIATE` outcome, `SCORE_IMMEDIATE`/`RULE_ALWAYS` become *it would have been a DM right away, but* + the downgrade reasons. `MENTIONED` on a DM adds the native-ping distinction. New wording: `RULE_NEVER`, and new text for `NATIVE_PING_DUPLICATE`. No schema change; the module dependency inbox → delivery already existed.

## DEV-24 implementation note
The web's section saves (`PUT …/member/topics|keywords|channels|events|notifications`) take an optional `previous`: the `ProfileDto` (or `EnrollmentDto`) the page loaded. `MemberDashboardService` compares only that section with the stored one, order-insensitively: topics and muted topics; keywords and always-keywords; important and ignored channels; kinds and followed own-kind ids; or mode, digest time, time zone, quiet start/end and hourly limit. A difference throws `UserError("…changed by someone else…")`, which the existing handler maps to **409 CONFLICT**. With no `previous` nothing is compared (backward compatible). The web keeps a `seen` copy (set on load, after every save, and after kind changes), sends it, and reloads on 409. Built bundle: `index-DCOhMjIA.js`. No schema change.

## DEV-25 implementation note
Flyway **V14**: `member_preference(user_id pk, combine_digests, updated_at)` (`enrollment.MemberPreferences`). Its row is deleted on `EnrollmentChanged(status = null)` (forget) when the member has no enrollment left. `EnrollmentService.allFor(userId)` lists a member's servers.

`InboxService.everywhere(userId, stillMember, Filter, page)` skips a server and lists it as `Unavailable` when the member is `LEFT`, the server has no active policy (`BOT_REMOVED`), or the web's `stillMember` check (Discord membership, `DiscordDirectory.member`) fails (`NOT_A_MEMBER`). For every other server it reads up to 500 recent decisions (`DecisionQueries.recent`, ≤ 7 days, not `SUPPRESS`), applies the kind and outcome filters and the per-item `visibleItem` check, then merges, sorts newest first and pages by 20.

Web: `GET /api/me/inbox?server=&kind=&outcome=&days=&page=` returns `EverywhereResponse`; unknown kinds or outcomes get 400. `PUT /api/me/preferences {combineDigests}` needs the CSRF header. The SPA route is `/inbox` (forwarded by `SpaForwardController`), component `AllServersInbox`, bundle `index-KEXzALe_.js`.

Digest: `DigestService.runDue` groups candidates by member. A member who combines and has 2+ servers gets `sendCombined` when any server is due: each server is `prepare`d (same checks as its own digest), the result is composed by `composeCombined` (heading per server, ≤ 15 lines, ≤ 2,000 characters) and sent once, and every included server is marked digested for its own local date.

## DEV-26 implementation note
`inbox.FollowUpService.followUps(userId, stillMember, includeClosed)` uses the same server rules as DEV-25 (`InboxService.usableServers`, now shared). For each usable server it reads up to 500 decisions of the last 14 days (`DecisionQueries.recentForFollowUps`: as `recent`, plus `SUPPRESS` decisions whose reason is `NATIVE_PING_DUPLICATE`, never a "never" setting). It keeps the newest visible decision per message (`InboxService.visibleItem`) and classifies it from `FactExtractor` (as written) and the decision's kind:
- `ASKS_YOU` = `DIRECT_REQUEST`/`TASK` and the member is in the stored `mentionedUsers`;
- `DEADLINE` = a deadline fact;
- `ACTION` = an action fact (owner as written, or "no owner stated");
- `CHANGE` = cancelled or moved.

Timelines: the member's `IMMEDIATE` decisions on `INCIDENT`/`SECURITY_ALERT` → `DecisionQueries.clusterOf` / `cluster` → `JournalReader.clusterMessages` (newest non-deleted revision per message), filtered by `MemberAccess.canView` and labelled reported / update / fixed (`created_at = resolved_at`). Marks: Flyway **V15** `follow_up_state(guild_id → guild on delete cascade, user_id, message_id, state DONE|DISMISSED)`. `setState` accepts only a message that is currently one of the member's follow-ups; OPEN deletes the row; `/attention forget` deletes the member's rows in that server.

Web: `GET /api/me/follow-ups?all=`, `PUT /api/me/follow-ups/{guild}/{message} {state}` (CSRF header), SPA route `/follow-ups`, component `FollowUps`, bundle `index-Cgc-8EOR.js`.

## DEV-27 implementation note
Flyway **V16**: `guild_policy.read_embeds`, `read_attachment_names`, `read_forum_tags`, `read_scheduled_events` (all `false`), and `source_event.origin` may be `SCHEDULED_EVENT`.

Policy: `GuildPolicy.Sources` (older constructors default to `NONE`). `GuildService.setSources` is versioned like any policy change. `GuildPolicy.readsSource(channel, private, origin)`: for `SCHEDULED_EVENT` the switch is the scope, otherwise `reads`. It's used at ingest, in `Dispatcher.sendable` and in `InboxService.currentDeliveryItem`.

Messages:
- `MessageMapper.extras` → `IncomingMessage.Extras(embedTexts, attachmentNames, forumTags)`: only `EmbedType.RICH` (title, description, "name: value" fields, footer); file names; `ThreadChannel.getAppliedTags` when the parent is a forum.
- `IngestService.withSources` appends the enabled ones to the content (`\nattachment: …`, `\nforum tags: …`; at most 2,000 extra characters) **before** journaling. The webhook and bot gate is unchanged: embeds from non-allowed bots are still dropped.

Scheduled events:
- JDA intent `SCHEDULED_EVENTS` (not privileged) and cache flag `SCHEDULED_EVENTS`.
- `ScheduledEventListener`: create → `onCreate`; start time / name / description change and status `CANCELED` / delete → `onEdit`; `ACTIVE`/`COMPLETED` are ignored; no channel → skipped.
- `ScheduledEvents` builds the item: the "message" id is the event id, the channel is the event's channel, the text is plain (*Starts: yyyy-MM-dd HH:mm UTC*, *moved from … to …*, *cancelled*).
- `JournaledMessage.jumpUrl` → `https://discord.com/events/{guild}/{event}`.

Admin: `AdminCommands` adds a fourth button row (`src-embeds|files|tags|events`), `sourcesSummary` in `/admin setup` and `/admin status`. Web: `AdminPolicyDto.sources` / `UpdateAdminPolicyRequest.sources` (`SourcesDto`) and four switches; bundle `index-BTtYuUZ2.js`.

## DEV-28 implementation note
Flyway **V17** changes `attention_rule`:
- new columns `snoozed_until` and `expires_at`;
- kind `TEMPORARY` (condition `{type: TOPIC|KEYWORD, value}`);
- action `DIGEST`.

It also adds the `reminder(guild_id → guild on delete cascade, user_id, message_id, remind_at, status PENDING|SENT|CANCELLED|INBOX, reason)` table.

Profiles: `ProfileService.load(…, forMatching)`.
- `profiles(…)` (the rule index) skips snoozed rows and merges unexpired `TEMPORARY` values into the watched topics and keywords (a muted topic still wins). `profile(…)` (settings) lists snoozed rules and leaves temporary ones out, so a settings save can't make them permanent.
- `snoozeRule` / `resumeRule` / `snoozes` cover `COMPOSITE` and `CUSTOM_KIND` rows only; "until resumed" is stored as 9999-12-31. `addTemporary` (1–30 days, ≤ 10) / `temporary` / `removeTemporary`; expired rows are purged hourly.
- A snooze takes effect at once (`ProfileChanged`). An end takes effect within the rule index's 5-minute refresh.

Rule priority: `CustomRule.Action.DIGEST` → `Reason.CUSTOM_DIGEST` (relevance 0.8, explicit 0.6). `AttentionEngine` turns an `IMMEDIATE` into `DIGEST` with `RULE_DIGEST_ONLY:<rule>`, unless the alert is critical or the member also has an always / notify match or was mentioned.

Reminders: `inbox.ReminderService.set(user, guild, message, localDateTime)` reads the time in the member's time zone for that server; it must be in the future, within 30 days, and for a message they can open. `runDue` runs every minute and re-checks:
- opted in, and the server allows DMs;
- the message is still visible and not deleted (`JournalReader.current`);
- the message doesn't now say it was cancelled (`FactExtractor`);
- Quiet mode → `INBOX`; inside quiet hours → moved to `QuietHours.endAfter` (now public);
- DMs closed → cancelled.

`/attention forget` deletes the member's reminders in that server.

Web:
- `PUT …/member/rules/{id}/snooze {duration: 1h|1d|1w|forever|resume}`, `POST`/`DELETE …/member/temporary`, `PUT`/`DELETE /api/me/reminders/{guild}/{message} {at}`.
- The workspace gains `snoozedUntil` and `temporary`, and follow-ups gain `reminderAt`.
- Bundle `index-B56_XNqw.js`. Discord: `RuleForm` adds *Only in my digest*.

## DEV-29 implementation note
`InboxService.Filter` gains `text`, `topic` and `savedOnly` (`withSearch(words, topic, saved)`; words must be 2–100 characters, else `UserError` → 400).

`everywhere`:
- **Normal mode:** the same scan as DEV-25, plus `matches` (kind, outcome, `TOPIC:<topic>` reason) and `searched` (the stored, decrypted text contains the words, case-insensitive; never when the text is gone).
- **Saved mode:** for each usable server it reads `saved_item` (up to 500, newest first), then `DecisionQueries.latestFor`, then the same filters and `visibleItem`. That's why saved items aren't bound to the 7-day window.

Flyway **V18**: `saved_item(guild_id → guild on delete cascade, user_id, message_id, saved_at)`. There's no text column.

`inbox.SavedItems`:
- `save` (opted in, and the message is the member's own and visible) and `unsave`;
- `keys` (for the ★ flag);
- an hourly `purgeGone` (no live `source_event` left);
- forget → delete.

Web: `GET /api/me/inbox?q=&topic=&saved=` and `PUT`/`DELETE /api/me/saved/{guild}/{message}` (CSRF). `EverywhereItemDto` gains `messageId` and `saved`. Bundle `index-BPHaGv6z.js`.

## DEV-30 implementation note
- **Frozen held-out set:** `contracts/semantic/topic-meaning.json` (v1, 93 cases: `variant` / `paraphrase` / `negative`, split `tune` / `holdout`; generated once and committed).
- **`SemanticBenchmarkTests` (offline, in the normal suite):**
  - Rules use the real matching: `RuleIndex.compile` for one member watching every topic, then `PhraseMatcher.scan(Tokens.of(text))`.
  - Local fuzzy: `text.FuzzyTerms` (test code only). A common prefix of ≥ 5 letters with a length difference of ≤ 4, or a Damerau–Levenshtein distance of ≤ 1 (≤ 2 for words of 8+ letters), or two or three joined pieces. Only single-word terms of 5+ letters, never exact matches.
  - It scores the holdout (micro precision, recall, F1; unrelated chat matched) and counts corpus messages given a topic their labels lack, and pins the numbers.
- **`SemanticEmbeddingsLiveTests` (tag `live`, excluded by default):**
  - Embeds the topic profiles (`id: terms`), the set and the corpus with `text-embedding-3-small`.
  - Picks the cosine threshold (top 2) that maximises F1 on *tune*, then scores *holdout* and the corpus.
  - Writes `target/benchmarks/semantic-embeddings.json`.
- **Build:** `pom.xml` now excludes the groups `load,live`.
- **The bot:** no production code changed.

## DEV-31 implementation note
- **Templates:** `enrollment.SetupTemplates.ALL` (five `Template(id, name, description, topics, eventTypes, mode)`), checked by a test to use only lexicon topics, known kinds and real modes.
- **Discord:** `AttentionCommands.setupRows(topicOptions, draft)` adds a first row, the `attn:setup-template` select menu, and shows the draft's choices as the menus' defaults. The `setup-template` handler only calls `SetupDrafts.update` and re-renders the message (*Template: … Nothing is saved yet*); `setup-save` is unchanged.
- **Web:** `MemberWorkspaceResponse.setupTemplates` (`SetupTemplateDto`); onboarding buttons set the form's topics (known ones only), kinds and mode; `api.optIn` still needs the explicit button.
- **Accessibility:** `aria-pressed` on 7 chip toggles and the segmented topic buttons (`role=group` with a label), an always-present `aria-live` toast region, and a `.sr-only` class. Bundle `index-gOlSodZC.js` / `index-D8BjqC00.css`.

## Mention-DM setting implementation note
`EnrollmentService.setSkipNativePings(guild, user, skip)` (audited) updates `member_enrollment.skip_native_pings`, a column that already existed (default `true`) and is already used by the decision table's `NATIVE_PING_DUPLICATE` rule. No migration was needed.
- **Discord:** `AttentionCommands.notificationRows` adds the `notify-pings` toggle button, and `notificationsText` states the current choice.
- **Web:** `EnrollmentDto.skipNativePings` (a nullable `Boolean`, so an older page's `previous` without it isn't treated as stale), `NotificationsRequest.skipNativePings` (null = unchanged), and a switch on the Delivery tab. Bundle `index-BIyRBEMY.js`.
- **Why?:** the `NATIVE_PING_DUPLICATE` wording names `/attention notifications` and the web.

## Age-restricted opt-in implementation note
Flyway **V19** adds `guild_policy.read_age_restricted` and `member_enrollment.age_restricted_opt_in`, both `false`. The pieces:
- `GuildPolicy.Sources.ageRestricted` (the older 4-argument constructor defaults to `false`); `Enrollment.ageRestrictedOptIn`; `EnrollmentService.setAgeRestrictedOptIn` and `ageRestrictedOptIns(guild)`.
- `MemberAccess.ageRestricted(guild, channel)`: JDA `IAgeRestrictedChannel.isNSFW()`; for a thread, its parent.

Four checks:
1. **Ingest:** `MessageMapper` sets `Extras.ageRestricted` (scheduled events from their channel). `IngestService` drops the message unless the server allows it, like an unread channel.
2. **Candidates:** `CandidateEngine` excludes members who haven't opted in.
3. **Send time:** `Dispatcher.sendable` cancels with `AGE_RESTRICTED` if the server or the member turned it off since.
4. **Reading:** `InboxService.visibleItem` hides such items unless both are on, which also covers **Why?**, follow-ups, search and saved items.

UI:
- Discord: an admin button `src-age`, a member button `notify-age`, and the summaries.
- Web: `SourcesDto.ageRestricted` and `EnrollmentDto` / `NotificationsRequest.ageRestrictedOptIn`. They're nullable, so older clients that leave them out keep the current value. Two switches; bundle `index-4dVuqvQ7.js`.
