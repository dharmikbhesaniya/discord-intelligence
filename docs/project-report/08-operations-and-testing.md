# 8. Operations and testing

## 8.1 Requirements

- Java 21 (`export JAVA_HOME=$(/usr/libexec/java_home -v 21)` on macOS), Docker, Python 3 (standard library only), Node.js 22+ (only when rebuilding the frontend in `bot/web-ui/`).
- A Discord application with a bot token. *Server Members* and *Message Content* intents must be switched on in the Developer Portal; no review is needed below 10,000 users.

## 8.2 Run it

```bash
cd bot
cp .env.example .env            # then fill in DISCORD_BOT_TOKEN and CONTENT_KEY (openssl rand -base64 32); git-ignored
./mvnw -B -DskipTests package   # build the jar (+ SBOM)
docker compose --profile app --profile observability up -d --build   # bot + PostgreSQL + Prometheus
curl localhost:8081/actuator/health/readiness                        # {"status":"UP"} once connected to Discord
```

- Invite the bot: `https://discord.com/oauth2/authorize?client_id=<APPLICATION_ID>&scope=bot+applications.commands&permissions=66560`.
- In the server, run `/admin setup` (intelligence on, choose channels or **Read all channels**). Members run `/attention setup`.
- Stop: `docker compose --profile app --profile observability down`. Data stays in the `attention-pg` volume.

## 8.3 Monitor it

| What | Where |
|---|---|
| Web dashboard | `localhost:8080` (public in production: put HTTPS in front and set `WEB_SECURE_COOKIES=true`) |
| Health | `localhost:8081/actuator/health` (management port 8081: keep it private) |
| Metrics | `localhost:8081/actuator/prometheus`; Prometheus UI on `localhost:9090` |
| Alerts | `bot/ops/alerts.yml` (8 rules), unit test `bot/ops/alerts-test.yml` |
| Logs | `docker compose logs bot` (ids and counts only, never message text) |
| Per-message record | SQL in [live-testing.md §4](../../bot/docs/live-testing.md#4-observing-results) |
| Blocked by permissions | `attention_candidates_no_access_total` |

## 8.4 Test it

| Level | How | What it proves |
|---|---|---|
| Contracts | `python3 bot/tools/check_contracts.py` | the policy, cases and corpus agree; Python reproduces all 51 decisions |
| Automated | `cd bot && ./mvnw clean test` (Docker needed; `clean` matters: an IDE compiling into the same `target/` can hide compile errors, P72) | 599 tests: every flow, web API, validation check, gate and AI helper (scripted Claude) |
| Load | `./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none -Dload.fanout=190` | latency, throughput, storm behaviour |
| Soak | add `-Dload.seconds=3600 -Dload.fanout=150` | memory stays flat for an hour |
| Live, scripted | `python3 bot/tools/live_feed.py scenes` (webhooks, allow-listed) | real Discord end to end, without automating user accounts |
| Live, manual | [live-test-scenarios.md](../../bot/docs/live-test-scenarios.md) (310 cases, incl. AI cases A-01…A-29 and operator checks O-01…O-09) | Discord's real permissions, every setting, input checks, two servers, buttons, AI help, running the bot |

## 8.5 Routine tasks

| Task | Steps |
|---|---|
| Rotate the bot token | Developer Portal → Bot → **Reset Token** → update `bot/.env` → `docker compose --profile app up -d bot` |
| Upgrade | `git pull`, rebuild the jar, `docker compose --profile app up -d --build bot`; migrations run automatically |
| Vulnerability scan | `docker run --rm -v "$PWD/target/classes/META-INF/sbom:/src:ro" ghcr.io/google/osv-scanner:latest scan source -L /src/application.cdx.json` |
| Turn on AI help (P68, P69) | put `TYPESAFE_API_KEY` (Jev: decisions) and `ANTHROPIC_API_KEY` or `OPENAI_API_KEY` (writer: drafts and summaries) in `bot/.env` (keep `ATTENTION_DECISION_MODEL=auto`, `ATTENTION_WRITER_MODEL=auto`, or pick `claude` / `openai`), then restart (`docker compose --profile app --profile observability up -d bot`); each server admin turns AI on in `/admin setup` or the web dashboard and confirms the notice |
| Turn AI off | `ATTENTION_DECISION_MODEL=none` and/or `ATTENTION_WRITER_MODEL=none`, or one of `ATTENTION_AI_MEANING_MATCH` / `ATTENTION_AI_CLOSE_CALLS` / `ATTENTION_AI_RULE_DRAFTS` / `ATTENTION_AI_SUMMARIES=false`; or the admin turns it off per server |
| Cap AI spending | `ATTENTION_JEV_DAILY_LIMIT` (3000), `ATTENTION_CLOSE_CALL_DAILY_LIMIT` (1000), `ATTENTION_WRITER_DAILY_LIMIT` (300) calls per day across all servers; reset 00:00 UTC; then rules alone |
| Watch AI use and spend | Prometheus `attention_model_calls_total{feature,result}` (features `understand`, `close_call`, `summary`, `rule_draft`; results OK, FAILED, BUDGET, BREAKER_OPEN, DAILY_LIMIT), `attention_model_tokens_total{provider,direction}` and `attention_model_breaker_open{provider}` |
| Limited mode | `ATTENTION_MESSAGE_CONTENT_INTENT=false`, and turn the intent off in the portal |
| Local UI preview (no Discord) | run with `--spring.profiles.active=demo --attention.discord.enabled=false --attention.web.dev-login-enabled=true`; sign in as `1001` (Owner), `1002` (Member), or `1003` (New Member) |


## 8. New application-only manual functional test plan (2026-12-22)

Use [Chapter 11](11-manual-functional-testing.md) for recipient-specific execution, test guilds, profiles, expected routes, regression targets and evidence recording. It retains the existing functional cases and excludes infrastructure/operator-only checks. No new live results are recorded by this documentation change.

## DEV-01 test gate
Run `cd bot && ./mvnw test` with Java 21, Maven dependencies and Docker/Testcontainers available. Run `python3 tools/check_contracts.py` from bot/. Execute Chapter 11's delivery and digest permission-race cases using synthetic content and separate accounts. Do not mark DEV-01 closed before verifying all relevant cases and remaining requirements. No deployment work. Automated part done 2026-12-22 (354 passing, W-33).

## DEV-02 test gate
In a non-production Discord guild create public and private threads within a public parent, and public threads within a restricted parent. Use separate admin, invited and uninvited member accounts. Toggle all-channel skip-private and allow-private, verify journal and per-user output, edit a message and exercise Track this; compare actual results against Chapter 11. Run MessageMapperTests and ChannelScopeTests as part of the full Maven suite. No live results recorded. Automated part done 2026-12-22 (354 passing, W-33); live case S-19 in `bot/docs/live-test-scenarios.md`.

## DEV-03 test gate
Automated part done 2026-12-22 (356 passing). Live: case I-13 in `bot/docs/live-test-scenarios.md` (private first report, public cross-post, public confirmations), plus chapter 11's R-SEC-13…15.

## DEV-04 test gate
Automated part done 2026-12-22 (363 passing). Live: X-04 (with the **Why?** check), X-08 and X-09 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-SEC-16…19.

## DEV-05 test gate
Automated part done 2026-12-22 (370 passing). Live: W-22 and W-23 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-SEC-20…22. Operations: sessions are in the `web_session` table; `delete from web_session where user_id = <id>` signs that person out everywhere.

## DEV-06 test gate
Automated part done 2026-12-22 (376 passing). Live with a writer key: A-19, A-23 and A-24 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-AI-01…08.

## DEV-07 gate
Before any server other than the private test server: reset the bot token (R10; checked 2026-12-22, not yet reset), review the AI vendors' terms (R7), and fill in the policy checklist (`bot/docs/policy-checklist.md` §B). Chapter 11's R-SEC-23 stays BLOCKED until then.

## DEV-08 test gate
Automated part done 2026-12-22 (407 passing). Live: I-14 and I-15 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-CTX-01…09.

## DEV-09 test gate
Automated part done 2026-12-22 (414 passing). Live: I-16 and I-17 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-CTX-10…15.

## DEV-10 test gate
Automated part done 2026-12-23 (433 passing). Live: U-47 and F-15 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-LANG-01…08.

## DEV-11 test gate
Automated part done 2026-12-23 (439 passing). Live: U-48 and W-24 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-LANG-09…18.

## DEV-12 test gate
Automated part done 2026-12-23 (457 passing, clean build). Live: I-18 and I-19 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-LANG-19…28; Hindi/Gujarati results need a native speaker's review.

## DEV-13 test gate
Done 2026-12-23: 51 contract cases in Java and Python; clean build 470 passing. R-RULE-01 is harness-assisted; R-RULE-02…08 map to existing live cases (U-15, U-31, U-55, U-56, U-70, U-71, L-06, L-08).

## DEV-14 test gate
Automated part done 2026-12-23 (474 passing, clean build). Live: R-16 and W-25 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-RULE-09…14.

## DEV-15 test gate
Automated part done 2026-12-23 (477 passing, clean build). Live: F-16, F-17 and W-26 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-RULE-15…18.

## DEV-16 test gate
Automated part done 2026-12-23 (482 passing, clean build). Settings: `attention.pipeline.close-call-threads` (default 2) and `close-call-queue` (default 200); `attention_model_close_calls_skipped_total` counts close calls settled by the rules because the workers were busy. Live: A-25 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-AI-09…13.

## DEV-17: checking the AI keys
After startup the log shows one line, e.g. `AI check: Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone · ChatGPT (gpt-6-luna): working` (repeated every 6 hours). The same line appears in `/admin status` and on the web admin page. After replacing a key in `bot/.env`, restart the bot. Live: A-26 and O-08 in `bot/docs/live-test-scenarios.md`, plus chapter 11's R-AI-14…18.

## DEV-18: AI spending settings
New settings (in `bot/.env`, `compose.yaml` and `application.yml` under `attention.model.governance`): `ATTENTION_AI_SERVER_SHARE` (default 0.5: the most of each daily ceiling one server may use; set 1 for a single-server bot), `ATTENTION_AI_MAX_CONCURRENT` (default 4 calls at once per AI service) and `ATTENTION_SUMMARY_TIMEOUT` (default 6s). A bad value (share 0 or above 1, concurrency below 1) stops the bot at startup with a clear message. The day's counts are in table `model_daily_usage`. To see today's usage: `select quota, guild_id, used from model_daily_usage where day = current_date order by quota, guild_id;` (guild 0 = all servers). Metric `attention.model.calls{result=SERVER_DAILY_LIMIT|BUSY}` counts calls stopped by the new rules. Live: A-27, A-28, plus chapter 11's R-AI-19…24.

## DEV-19: large fan-outs
Nothing to configure. In Grafana or `/actuator/prometheus` on the management port, `attention.candidates.deferred` counts DMs queued for a later batch and `attention.candidates.overflow` counts members past 1000 who got the message in their inbox only. The fan-out is tested only with synthetic members (`FanOutBatchTests`; benchmark `-Dload.fanout=N`). Don't test it on a real server: it would DM real accounts. Chapter 11's R-DEL-01…03 describe the fixture checks.

## DEV-20: digest and combined DM size
Nothing to configure. If a digest can't be sent, the log says *Digest for member … failed (…); will retry next minute* or *can't be sent (…); skipped today*. A DM that Discord refuses before sending ends `DEAD` with `INVALID_MESSAGE` (see `dead_letter`). Live: F-18, F-19, plus chapter 11's R-DEL-04…09.

## DEV-21: messages without text
Metric `attention.pipeline.no_text` counts messages the pipeline skipped because the bot has no text for them (journaled before anyone opted in, or the text expired before processing). It is normal right after a server's first members opt in; a steady rise means processing lags behind the server's text lifetime. Live: L-13, L-14, plus chapter 11's R-DEL-10…15.

## DEV-22: queued DMs and member choices
Nothing to configure. An outbox row `CANCELLED` with `last_error = 'MOVED_TO_DIGEST'` means the member switched to Digest only or Important only after the DM was queued; the item is in their digest. Live: U-94, U-95, plus chapter 11's R-DEL-16…20 (P70 on a real account: U-75, U-76).

## DEV-23: explanations
Nothing to configure. **Why?** now reads `delivery_outbox` for the decision, so what it says matches the outbox status and `last_error` (e.g. `CANCELLED / RESOLVED_BEFORE_SEND` → *a DM was planned but not sent: the problem was reported fixed before it went out*). Live: F-20, F-21, plus chapter 11's R-UI-01…05.

## DEV-24: stale web saves
Nothing to configure. A `409` on `PUT /api/servers/{g}/member/…` with *changed by someone else* is expected when a member saves from an old page; the page reloads itself. Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`; the built files are committed under `src/main/resources/static`). Live: W-27, W-28, plus chapter 11's R-UI-06…12.

## DEV-25: All servers inbox and combined digest
Nothing to configure; migration V14 runs at startup. The page is `/inbox` (link **All servers inbox** on the server list); its API is `GET /api/me/inbox` and `PUT /api/me/preferences`. Who combines digests: `select count(*) from member_preference where combine_digests;`. Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`). Live: W-29, W-30, plus chapter 11's FUT-01/FUT-02.

## DEV-26: follow-ups
Nothing to configure; migration V15 runs at startup. The page is `/follow-ups` (button **Follow-ups** on the server list); its API is `GET /api/me/follow-ups` and `PUT /api/me/follow-ups/{guild}/{message}`. Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`). Live: W-31, W-32, plus chapter 11's FUT-03.

## DEV-27: extra message sources
- Each server's admin turns them on in `/admin setup` (the fourth row of buttons) or on the web **Server settings → Extra message sources**; `/admin status` lists them.
- Migration V16 runs at startup.
- The bot now also asks Discord for the **Guild Scheduled Events** intent. It isn't privileged, so there's no portal toggle, but the bot must be restarted to get it.
- An embed-only alert from a monitoring tool also needs that webhook's id in `ATTENTION_INGEST_ALLOWEDWEBHOOKIDS`, as before.
- Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`).
- Live: S-20, S-21, plus chapter 11's FUT-04.

## DEV-28: timing controls
- Nothing to configure. Migration V17 runs at startup. Reminders are sent by a job every minute (off with `attention.digest.enabled=false`, like digests).
- Pending reminders: `select count(*) from reminder where status = 'PENDING';`.
- Why one wasn't sent: `select status, reason from reminder …`. Reasons are `NOT_AVAILABLE`, `SOURCE_CANCELLED`, `QUIET_MODE`, `DM_NOT_ALLOWED` or `DM_CLOSED`.
- Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`).
- Live: F-22, F-23, plus chapter 11's FUT-05.

## DEV-29: search and saved items
Nothing to configure; migration V18 runs at startup. API: `GET /api/me/inbox?q=…&topic=…&saved=true`, `PUT`/`DELETE /api/me/saved/{guild}/{message}`. Saved items whose message is gone are deleted hourly. Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`). Live: W-33, W-34, plus chapter 11's FUT-06.

## DEV-30: meaning-matching benchmark
- **Offline part:** runs with every build (`SemanticBenchmarkTests`).
- **Live embeddings comparison (paid, a fraction of a cent, synthetic text only):** `OPENAI_API_KEY=… ./mvnw test -Dtest=SemanticEmbeddingsLiveTests -Dsurefire.excludedGroups=none`. Results go to `target/benchmarks/semantic-embeddings.json`.
- **`live` tag:** tests with `@Tag("live")` are now excluded from normal runs, like `load`.
- **Set version:** if the frozen set changes, bump its `version` and re-pin the numbers.

## DEV-31: templates and accessibility
Nothing to configure. Templates are in `SetupTemplates.java`; change them there (a test checks they use real topics and kinds). Rebuild the web bundle after pulling (`cd bot/web-ui && npm run build`). Live: U-96, W-35 (keyboard and screen reader), plus chapter 11's FUT-08.

## Age-restricted channels
Migration V19 runs at startup. Admins enable them with **Age-restricted** in `/admin setup` or the web; members with **Include age-restricted channels** in `/attention notifications` or the web Delivery tab. A cancelled DM shows `last_error = 'AGE_RESTRICTED'` in `delivery_outbox`. Rebuild the web bundle after pulling. Live: P-67, S-29.
