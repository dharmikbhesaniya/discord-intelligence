# 4. How it works

## 4.1 Technology

| Part | Choice |
|---|---|
| Language and runtime | Java 21 (virtual threads) |
| Framework | Spring Boot 4.2, Spring Modulith 2.2 (enforced module boundaries) |
| Web UI | React 19 + TypeScript + Vite (`bot/web-ui/`), bundled into `src/main/resources/static/` |
| Discord library | JDA 6.7 (gateway WebSocket + REST) |
| Database | PostgreSQL 17, schema managed by Flyway (migrations V1–V8) |
| Metrics | Micrometer + Prometheus |
| Tests | JUnit 5, AssertJ, Testcontainers (real PostgreSQL), ArchUnit/Modulith checks |
| Packaging | Distroless container (non-root), Docker Compose |
| Optional AI | TypeSafe Jev (structured classification API) |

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
| `understanding` | rule-based classifier, optional AI model with circuit breaker |
| `attention` | decision table (from the policy contract), clusters, processing lanes |
| `delivery` | outbox, dispatcher, DM composer and sender |
| `inbox` | digest, inbox, explanations, feedback |
| `audit` | audit log (ids and counts only) |
| `web` | Discord OAuth2 login, signed session cookies, REST API (`AuthController`, `DashboardController`), SPA forwarding, and JDA permission directory |

## 4.3 Pipeline: from message to DM

```
Discord gateway event
  → events: ingestion checks (bot? system? server on? channel in scope? bot can see it?)
          → journal row (encrypted text if anyone in the server opted in)
  → attention (urgent or normal lane, virtual threads; a sweeper picks up anything missed)
      → understanding: kind, topics, urgency, actionability, confidence (rules; AI only if unsure and allowed)
      → cluster: replies/threads join their incident, cross-posts join the first copy, else same channel+kind in a
                 time window; crowd confirmation (3 people in the conversation) → confirmed incident; resolution, reopening
      → candidates: members whose own settings match → minus muted/ignored/never → access check #1
      → decision per candidate (score + rules) → stored with reasons
      → urgent DM → outbox row (same transaction)
  → delivery dispatcher (woken after commit, 1 s safety poll)
      → send-time checks (deleted? resolved? still opted in? access check #2 / share still valid?)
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

39 golden decision cases are reproduced exactly by the Java decision table **and** by an independent Python implementation (`check_contracts.py`). This proves the spec, the cases and the code agree.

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

## 4.7 Configuration

| Setting (environment variable) | Default | Meaning |
|---|---|---|
| `DISCORD_BOT_TOKEN` | — | required unless `ATTENTION_DISCORD_ENABLED=false` |
| `CONTENT_KEY` | — | required; 32 random bytes, base64; keep stable |
| `ATTENTION_MESSAGE_CONTENT_INTENT` | true | false = limited mode |
| `ATTENTION_INGEST_ALLOWEDWEBHOOKIDS` | empty | webhooks treated like members |
| `ATTENTION_MODEL_PROVIDER`, `TYPESAFE_API_KEY` | rules | `jev` enables the optional AI model |
| `DISCORD_CLIENT_ID`, `DISCORD_CLIENT_SECRET`, `WEB_REDIRECT_URI` | — | Discord OAuth2 web login settings (`WEB_DEV_LOGIN_ENABLED` for local testing, `WEB_SECURE_COOKIES` for HTTPS) |
| `MANAGEMENT_PORT` | 8081 | port for health and metrics (private) |
| `WEB_DEV_LOGIN_ENABLED` | false | local dev sign-in; refused at startup unless Discord is disabled |
| `WEB_SECURE_COOKIES`, `WEB_SESSION_TTL_HOURS` | false, 168 | cookie `Secure` flag (true behind HTTPS); web session lifetime |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | local | PostgreSQL |
| delivery: global per second / per member seconds / attempts / concurrency | 30 / 5 / 5 / 8 | dispatcher limits |
| model: timeout / min rule confidence / calls per minute per server | 800 ms / 0.7 / 60 | AI limits |
