# Attention Bot (external Discord bot — Track A)

Tells each opted-in member about the messages that matter **to them**, in the channels the server allows and the member can see. Design: [bot technical blueprint](../docs/plan/bot-technical-blueprint.md). Scoring spec: [plan README §4](../docs/plan/README.md#4-canonical-scoring-spec-policy_version--1).

## Status

| Milestone | State |
|---|---|
| **M0 — Contracts & data** | **done**: policy, schemas, lexicons, test guild, 33 golden decision cases, 40 golden understanding cases, 1,000-row synthetic corpus, checker, policy checklist (Discord questions still open) |
| **M1 — Skeleton** | **code done, 13 tests passing**: Java 21, Spring Boot 4.2, JDA 6.7, Spring Modulith; JDA connection with the planned intents, fail-fast on missing/invalid token or disallowed intents, `/admin status`, health/readiness endpoints. **Exit criterion (bot online in your test server) needs your Discord token** — see below |
| **M2 — Config & enrollment** | **done, 69 tests passing** (integration tests on real PostgreSQL via Testcontainers): Flyway schema, `/admin setup` (on/off, channels, DMs, retention, stale-edit protection), `/attention setup` with consent, `/attention topics|keywords|channels|events|notifications|profile|pause|resume|forget`, audit log, member-left handling |
| **M3 — Ingestion** | **done, 96 tests passing**: message journal (one row per revision), AES-256-GCM text encryption with expiry and a purge job, ingestion checks V-ING-01…10, edits (stale/no-op skipped), deletes (text wiped at once), thread/forum handling, catch-up after restarts (≤ 100 messages / 1 h per channel), full M0 corpus replay test |
| **M4 — Candidates & access** | **done, 121 tests passing**: compiled per-server rule index (whole-word phrase matching on topics/keywords), candidates from topics, keywords, always-keywords, mentions, role mentions, @everyone and important channels; muted topics / ignored channels / author removed; access check fails closed incl. private-thread membership; only opted-in members cached by JDA and loaded on startup; corpus baseline: recall 0.856 vs labels, 0.93 candidates per message, zero unauthorized candidates. Live check: [docs/live-permission-checklist.md](docs/live-permission-checklist.md) |
| **M5 — Decide & deliver** | **done, 182 tests passing**: rule-based understanding (E01 baseline), event clusters, event-type candidates, the decision table from the contract (Java reproduces all 39 golden cases), priority lanes + sweeper, transactional outbox, dispatcher with send-time checks, rate limits, retries and dead-letter, DMs with a preview, a link and "why you're seeing this". Persona demo: the outage reaches backend + DevOps in < 2 s, nobody else. Corpus: 92.4% of need-to-know reached, 10/10 pushes correct |
| **M6 — Lifecycle** | **done, 201 tests passing**: daily digest at each member's local time, `/attention inbox` (paged), `/attention why <message link>`, signed **Useful / Not useful / Why?** buttons on every DM, "Not useful" → reason → *suggested* settings change applied only on **Apply**, edits re-evaluated (unsent DM replaced, "Updated:" only on escalation), deletes cancel pending DMs at once, `/attention forget` also removes decisions/deliveries/feedback, removed servers purged after retention, old messages expire. Acceptance gates 1–4, 6, 7 covered by tests |
| **M7 — Optional AI model** | **done, 219 tests passing (1 skipped: real-Jev comparison, needs a key)**: provider-neutral model interface, TypeSafe Jev client (contract confirmed on docs.typesafe.ai), used only when the server admin enables it **and** rules are unsure; redacted input (no ids, secrets, emails; ≤ 1,000 chars), schema/range checks, 800 ms timeout, circuit breaker, per-server budget, called outside the DB transaction; model outage → rules, nothing lost (gate 5) |
| **M8 — Hardening & accuracy** | **done, 509 tests passing**: load 100/s + 300/s burst (p95 decision 5 ms, first DM ≤ 328 ms, 0 lost), 1-hour soak (363k messages, memory flat), 190-member fan-out in 6.5 s, queued urgent DMs combined into one during incident storms (P59), chaos tests, Prometheus metrics + 8 alert rules, security review, SBOM + vulnerability scan (no known issues), non-root container. Accuracy work on a separate development set; gate 8 beats a keyword bot (precision 0.902 vs 0.515, urgent recall 0.936 vs 0.795); limited mode + *Track this*. Plan audit: [implementation-audit.md](../docs/plan/implementation-audit.md) |
| **M9 — Submission** | package ready: [docs/submission.md](docs/submission.md); live testing on Discord: [docs/live-testing.md](docs/live-testing.md); demo video needs your live server |

## Layout

```
bot/
 ├─ pom.xml, mvnw     Maven build (wrapper: no global Maven needed)
 ├─ src/main/java/app/attention/
 │   ├─ discordadapter/   JDA connection, intents, command + component routing, health, fail-fast
 │   ├─ guild/            install/remove tracking, server policy, /admin
 │   ├─ enrollment/       opt-in, pause, forget, delivery settings, /attention
 │   ├─ profile/          explicit Attention Profile (topics, keywords, channels, event types)
 │   ├─ events/           message journal: ingestion checks, encryption, edits/deletes, purge, catch-up
 │   ├─ authorization/    can this member see the message now? (JDA state, private threads, fail closed)
 │   ├─ candidates/       compiled rule index and candidate selection
 │   ├─ text/             shared tokenizer and phrase matcher
 │   ├─ understanding/    rule-based event type, topics, urgency, actionability
 │   ├─ attention/        decision table (policy contract), clusters, pipeline lanes + sweeper
 │   ├─ delivery/         outbox, dispatcher, DM composer and sender
 │   ├─ inbox/            digest, /attention inbox and why, feedback buttons and suggestions
 │   └─ audit/            audit log (ids and counts only)
 ├─ src/main/resources/db/migration/   Flyway SQL
 ├─ compose.yaml          local PostgreSQL 17
 ├─ src/test/java/…       modularity, startup/health, config validation, commands
 ├─ contracts/   language-neutral source of truth (see contracts/README.md)
 ├─ tools/       generate_corpus.py, check_contracts.py (Python 3, standard library only)
 └─ docs/        policy-checklist.md, live-permission-checklist.md
```

## Commands

```bash
# Check every contract artifact (schemas, policy, golden cases, corpus). Exit 1 on any problem.
python3 bot/tools/check_contracts.py

# Regenerate the synthetic corpus after changing corpus/templates.json (deterministic).
python3 bot/tools/generate_corpus.py
```

The checker includes a reference implementation of the decision table. The Java bot must reproduce `contracts/golden/decision-cases.json` exactly; the Python reference exists only to prove the hand-written cases are consistent with the spec.

## Build and test (Java)

Needs JDK 21. On this machine it's installed but not the default, so point `JAVA_HOME` at it:

```bash
cd bot
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
./mvnw verify                                   # compile + all tests (needs Docker running for the database tests)
docker compose up -d                            # local PostgreSQL on :5432 (db/user/password: attention — local only)
export CONTENT_KEY=$(openssl rand -base64 32)   # encrypts stored message text; keep the same value between runs
java -jar target/attention-bot-0.1.0-SNAPSHOT.jar --attention.discord.enabled=false   # run without Discord
curl localhost:8081/actuator/health/readiness
```

## Connect it to your private test server (one-time, done by you)

1. [Discord Developer Portal](https://discord.com/developers/applications) → **New Application** (a name without "Discord", e.g. "Attention Bot Dev").
2. **Bot** tab → **Reset Token** → copy it. Treat it like a password; never paste it in chat or commit it.
3. **Bot** tab → *Privileged Gateway Intents* → enable **Server Members Intent** and **Message Content Intent** (no review needed while fewer than 10,000 users can see the app — Discord's rule since 10 June 2026; it used to be 100 servers).
4. Create a private test server you own (synthetic data only — see the policy checklist).
5. Invite the bot with exactly the planned permissions (View Channels + Read Message History = `66560`):
   `https://discord.com/oauth2/authorize?client_id=<APPLICATION_ID>&scope=bot+applications.commands&permissions=66560`
6. Run it:
   ```bash
   export DISCORD_BOT_TOKEN='<your token>'
   export CONTENT_KEY='<output of: openssl rand -base64 32>'   # keep it; a new key makes stored text unreadable
   export JAVA_HOME=$(/usr/libexec/java_home -v 21)
   cd bot && docker compose up -d && ./mvnw spring-boot:run
   ```
7. In your server, type `/admin status`. You should get a private reply with ping, server count and uptime. `curl localhost:8081/actuator/health/readiness` should say `UP`.
8. Try the M2 flow:
   - `/admin setup` → **Turn intelligence on**, then pick the channels the bot may read, or click **Read all channels** (every channel the bot can see, minus a skip list; private channels only if you allow them).
   - `/attention setup` (as any member) → read the notice, pick topics, kinds of messages and a delivery mode → **Save and opt in**.
   - `/attention keywords`, `/attention channels`, `/attention notifications` to fine-tune; `/attention profile` to see everything; `/admin status` now shows the opted-in count.
   - **Own rules:** `/attention rules` → **Add a rule** (words, topics, kinds of message, channels → notify now / important / never) or **Describe in words…**; or right-click any message → **Apps → Alert me like this**.
   - **Own message kinds:** `/attention events` → **Add your own kind…** (a name and the words that mean it, e.g. *Customer complaints: refund, chargeback*), then follow it like a built-in kind; also in the web dashboard's Message Kinds card.
   - **Server topics (admins):** `/admin topics action:add or update name:qa words:staging, test env`.
   - **Share urgent alerts with people who can't open a channel (admins):** `/admin share action:add channel:#prod role:@QA` — they get a summary only, never the text.
   - `/attention forget` deletes everything about you in that server.

   - Post a message in an included channel: it's journaled (text encrypted, deleted after the retention you set). Check with
     `docker compose exec postgres psql -U attention -c "select message_id, revision, op, content_enc is not null as has_text from source_event"`.
     Messages in channels you didn't include are never stored.

   - **Get a notification (M5):** as a member watching topic `redis` with "Incidents & outages" selected, have another
     account post `Production Redis is down, checkout API returning 500 errors` in an included channel you can see.
     You get a DM within a couple of seconds: what happened, where, a short preview, **Open message**, and
     *Why you're seeing this*. Members who can't see the channel, or don't match, get nothing.
   - **Optional AI help (M7, P68, P69):** AI is asked only where the rules are unsure, with daily limits. Put keys in
     `bot/.env` (never in chat) and restart: `TYPESAFE_API_KEY` for **Jev**, the only model that makes judgment calls
     (what kind of message and how urgent when the rules are unsure; match by meaning to followed topics and own kinds;
     close calls right at the DM line), and `ANTHROPIC_API_KEY` (Claude, `claude-haiku-5-5`) **or** `OPENAI_API_KEY`
     (ChatGPT, `gpt-6-luna`) for the **writer**, which only drafts rules from *Describe in words* and writes one-line
     summaries of long messages. Without a Jev key the rules decide alone; the writer never decides. Then
     `/admin setup` shows **AI model…**, which explains what is sent and needs confirmation. Compare rules vs. Jev on
     the synthetic golden cases: `TYPESAFE_API_KEY=... ./mvnw test -Dtest=JevComparisonTests`.
   - **Lifecycle (M6):** press **Not useful** on a DM → pick a reason → you're offered a change (e.g. "Mute the topic
     redis"); nothing changes unless you press **Apply**. `/attention inbox` lists the last 7 days; `/attention why`
     with a message link explains any decision. Calm-but-relevant messages arrive in one daily digest at your time.

If the token is wrong the bot stops with "The provided token is invalid!". If the intents aren't enabled it stops with a hint naming the switches in step 3.

## Run modes and operations

| Setting (env var) | Default | Meaning |
|---|---|---|
| `DISCORD_BOT_TOKEN` | — | required unless `ATTENTION_DISCORD_ENABLED=false` |
| `CONTENT_KEY` | — | required; `openssl rand -base64 32`; keep it stable |
| `ATTENTION_MESSAGE_CONTENT_INTENT` | `true` | `false` = **limited mode** (no privileged intent): only messages that mention the bot or are shared with *Apps → Track this* are read |
| `TYPESAFE_API_KEY` / `ATTENTION_JEV_MODEL` | — / `jev-1.16.0` | Jev, the decision model (admins still opt in per server) |
| `ATTENTION_DECISION_MODEL` | `auto` | `auto` (Jev when its key is set) or `none` (rules decide alone) |
| `ATTENTION_WRITER_MODEL` | `auto` | `auto` (Claude if `ANTHROPIC_API_KEY`, else ChatGPT if `OPENAI_API_KEY`), `claude`, `openai` or `none` |
| `ANTHROPIC_API_KEY` / `ATTENTION_CLAUDE_MODEL` | — / `claude-haiku-5-5` | writer option 1 |
| `OPENAI_API_KEY` / `ATTENTION_OPENAI_MODEL` / `ATTENTION_OPENAI_REASONING_EFFORT` | — / `gpt-6-luna` / `none` | writer option 2 (`low` for bigger OpenAI models) |
| `ATTENTION_JEV_DAILY_LIMIT` / `ATTENTION_CLOSE_CALL_DAILY_LIMIT` / `ATTENTION_WRITER_DAILY_LIMIT` | `3000` / `1000` / `300` | daily call ceilings across all servers (reset 00:00 UTC); then rules alone |
| `ATTENTION_MODEL_TIMEOUT` / `ATTENTION_MODEL_CALLS_PER_MINUTE` | `3s` / `60` | per AI call; per server and AI job |
| `ATTENTION_AI_CLOSE_CALL_BAND` | `0.05` | how close to the DM line (0.85) counts as a close call |
| `ATTENTION_AI_MEANING_MATCH` / `ATTENTION_AI_CLOSE_CALLS` / `ATTENTION_AI_RULE_DRAFTS` / `ATTENTION_AI_SUMMARIES` | `true` | switch single AI jobs off |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | local Compose | PostgreSQL connection |
| `DISCORD_CLIENT_ID` / `DISCORD_CLIENT_SECRET` / `WEB_REDIRECT_URI` | from the bot / — / `http://localhost:8080/oauth2/callback` | Discord sign-in for the web dashboard (add the redirect URL under OAuth2 → Redirects) |
| `WEB_SECURE_COOKIES` | `false` | `true` when the dashboard is served over HTTPS |
| `WEB_DEV_LOGIN_ENABLED` | `false` | local dev sign-in; **refused at startup while Discord is enabled** (demo profile and tests only) |
| `MANAGEMENT_PORT` | `8081` | health and metrics; keep private (8080 is the web dashboard) |

```bash
./mvnw -DskipTests package                                  # jar (+ SBOM in target/classes/META-INF/sbom)
CONTENT_KEY=... docker compose --profile app up -d --build  # bot + PostgreSQL in containers (non-root, distroless)
docker compose --profile observability up -d               # Prometheus with ops/alerts.yml on :9090
curl localhost:8081/actuator/prometheus                     # metrics (management port 8081: keep it private; 8080 is the web dashboard)
./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none -Dload.rate=100 -Dload.seconds=60   # load benchmark
```

Reports: [benchmark report](docs/benchmark-report.md) · [security review](docs/security-review.md) · [policy checklist](docs/policy-checklist.md) · [live permission checklist](docs/live-permission-checklist.md).

## Before going beyond the test server

- Work through [docs/policy-checklist.md](docs/policy-checklist.md) section B.
