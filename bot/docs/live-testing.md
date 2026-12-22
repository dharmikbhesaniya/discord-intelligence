# Testing the bot on a real Discord server

Research notes and a step-by-step plan, 2026-12-06. The automated suite (289 tests) replaces Discord at the edges; this document covers what only a real server can show: Discord's own permission calculation, real DMs and buttons, real latency, and how the bot feels to people.

## 1. Summary

1. **Use a private test server, two bot applications, and synthetic messages only.** One app for development on your laptop and one for the demo/container, so two running copies never share a token.
2. **Messages come from two sources:** real test accounts operated by people, and **channel webhooks** driven by `tools/live_feed.py`. The bot reads only the webhooks you allow-list. Automating user accounts is not an option: Discord forbids self-bots.
3. **Results are checked three ways:** DMs in the persona accounts, `/attention inbox` and `/attention why`, and the `decision` and `delivery_outbox` tables.
4. Work through the sessions in §5. Start with a 15-minute smoke test, then the demo scenes, then the permission checklist and lifecycle. A longer corpus feed comes last.

## 2. Facts that shape the plan

| Fact | Consequence | Source |
|---|---|---|
| Automating a normal user account ("self-bot") is forbidden and can get the account terminated | Persona accounts are operated by hand. Automated traffic comes from webhooks, never from user tokens | [Discord support: automated user accounts](https://support.discord.com/hc/articles/115002192352) |
| Since 10 June 2026, privileged intents (Message Content, Server Members) are a portal toggle while **fewer than 10,000 unique users** can see the app; above that they need review, renewed yearly | A private test server needs no review | [Privileged intent review](https://docs.discord.com/developers/gateway/getting-started-with-privileged-intent-review) |
| Execute Webhook supports per-message `username`, `allowed_mentions` and `?wait=true` (returns the message); content ≤ 2,000 chars | The feeder can label each message with the persona it plays, ping only intended members, and print message ids | [Webhook resource](https://docs.discord.com/developers/resources/webhook) |
| The bot drops all bot and webhook messages **except webhook ids in `attention.ingest.allowed-webhook-ids`** (V-ING-01) | Allow-list exactly the feed's webhooks | `IngestGate`, `application.yml` |
| Server templates copy channels, roles and permission overwrites (not messages or members) | Build the fixture server once, then recreate it from a template link | [Server templates](https://support.discord.com/hc/en-us/articles/360041033511) |
| The bot uses the gateway (outbound WebSocket) and registers slash commands per server | No public URL, tunnel or open port is needed. Commands appear at once (global commands can take a while) | `JdaConfiguration`, `InteractionRouter` |
| A bot can DM a member only if they share a server and the member allows DMs from server members | Every persona must keep *Privacy → Direct Messages from server members* **on**. Turning it off on one account tests the closed-DM path (`FAILED_DM_CLOSED`) | Discord privacy settings; `Dispatcher` |
| In-memory limits assume one bot process (R4) | Never run your laptop and the container with the same token at the same time | [security review](security-review.md) R4 |

## 3. Environment

### 3.1 Applications

| App | Runs where | Token env var | Use |
|---|---|---|---|
| *Attention Bot Dev* | `./mvnw spring-boot:run` on your laptop | `DISCORD_BOT_TOKEN` | daily testing, debugging |
| *Attention Bot Demo* | `docker compose --profile app up -d` | `DISCORD_BOT_TOKEN` (separate value) | demo, multi-day runs (digest) |

Create each one as described in [README](../README.md#connect-it-to-your-private-test-server-one-time-done-by-you), steps 1–5 (permissions `66560`: View Channels + Read Message History). Keep a separate `CONTENT_KEY` for each app and keep it stable: a new key makes the stored text unreadable.

### 3.2 Server

1. Create the server and the roles `engineer`, `oncall`, `design`, `moderator`, `pm`.
2. Create the channels from the table in [demo-script.md §1](demo-script.md#1-setup-before-recording), with *View Channel* overwrites per role. Make #leads-private and #hr-private private.
3. In `/admin setup`, either pick channels or click **Read all channels** (everything the bot can see, minus a skip list; private channels only after **Also read private channels**). For private channels, also give the **bot's role** *View Channel*, or it can't read there (V-ING-05).
4. Optional: *Server Settings → Server Template → Generate* and keep the link, so you can reset to a clean server in one step.
5. Turn on *User Settings → Advanced → Developer Mode* so you can copy user, channel and webhook ids.

### 3.3 Accounts

| Minimum (smoke test, 2 people) | Full persona demo |
|---|---|
| You as the admin who posts, plus one member who opts in | 5 persona accounts (p-backend, p-devops, p-designer, p-moderator, p-pm), one that never opts in, one that pauses |

Use separate browser profiles, or the client's account switcher, so each persona's DMs stay visible. Every account must be a real person's account or a test account you control. Each persona runs `/attention setup` with the interests from the [demo-script table](demo-script.md#1-setup-before-recording).

### 3.4 Webhook feed

1. For each channel you want to feed: *Edit Channel → Integrations → Webhooks → New Webhook → Copy Webhook URL*. The id is the number after `/webhooks/` in the URL.
2. Write `bot/tools/live-feed.local.json`. It is git-ignored because webhook URLs are secrets: anyone with one can post.
   ```json
   {"webhooks": {"incidents": "https://discord.com/api/webhooks/<id>/<token>", "random": "...", "announcements": "...",
                 "design": "...", "leads-private": "...", "general": "...", "backend": "...", "devops": "..."},
    "members":  {"p-backend": "<user id>", "p-devops": "<user id>", "p-designer": "<user id>",
                 "p-moderator": "<user id>", "p-pm": "<user id>"}}
   ```
3. Start the bot with the webhook ids allowed:
   ```bash
   export ATTENTION_INGEST_ALLOWEDWEBHOOKIDS=<id1>,<id2>,...
   ```
4. Feed:
   ```bash
   python3 bot/tools/live_feed.py scenes --dry-run         # check first
   python3 bot/tools/live_feed.py scenes                   # 6 demo scenes, 3 s apart
   python3 bot/tools/live_feed.py corpus --limit 100 --interval 5
   ```
   The feeder turns persona names into real mentions only for the members listed. It never allows `@everyone` or role pings, and it waits out 429 rate-limit replies.

**How a webhook message differs from a person's message:** the author is the webhook, so the persona named as poster isn't excluded as the author and may get its own message. To reproduce a scene exactly (scene 4: no self-notification for p-pm), post it by hand from that persona's account. Edits and deletes are also done by hand.

## 4. Observing results

| What | Where |
|---|---|
| DMs, buttons, "Why you're seeing this" | each persona's DMs |
| Everything the bot decided for a member | `/attention inbox`, `/attention why <message link>` |
| Bot health, opted-in count, mode | `/admin status`; `curl localhost:8081/actuator/health/readiness` |
| Decisions for recent messages | SQL below |
| Throughput, latency, failures | `curl localhost:8081/actuator/prometheus \| grep attention_`; Prometheus on :9090 with `--profile observability` |

```bash
docker compose exec postgres psql -U attention -c "
select s.message_id, s.channel_id, d.user_id, d.outcome, d.score, d.reason_codes, o.status, o.last_error
from decision d join source_event s using (event_id) left join delivery_outbox o using (decision_id)
where d.created_at > now() - interval '30 minutes' order by d.created_at desc limit 50"
```

Logs carry ids and counts only, never message text (`LogHygieneTests`).

## 5. Test sessions

Record each session (date, app, commit, result) in a table at the end of this file. Any access leak is a release blocker. For case-by-case checks (permissions by category, channel, role and member; every member setting; rules; lifecycle), use [live-test-scenarios.md](live-test-scenarios.md).

| # | Session | Time | Pass when |
|---|---|---|---|
| S1 | **Smoke:** `/admin status`, `/admin setup`, one member `/attention setup`, post *"redis is down"* by hand | 15 min | DM within ~2 s with a working **Open message** link; `/attention why` explains it |
| S2 | **Demo scenes:** `live_feed.py scenes`, then scene 4 by hand | 20 min | Outcomes match the [demo-script](demo-script.md#2-scenes) table (test-backed by `DemoScriptTests`) |
| S3 | **Permissions:** [live permission checklist](live-permission-checklist.md), rows 1–10 | 45 min | Every row as expected. This is the main thing only a live server can prove |
| S4 | **Lifecycle:** [demo-script §3](demo-script.md#3-lifecycle-live-only-1-minute): delete before send, escalating edit, Not useful → Apply, role removed, forget | 30 min | As described; after `/attention forget` the SQL above shows no rows for that member |
| S5 | **Limited mode:** restart with `ATTENTION_MESSAGE_CONTENT_INTENT=false` and turn the intent off in the portal; use *Apps → Track this* on a message | 15 min | Normal messages are ignored; a tracked message is evaluated; `/admin status` says limited mode |
| S6 | **Restart catch-up:** stop the bot, feed 5 messages, start it | 10 min | The 5 messages are decided after startup (≤ 100 per channel, ≤ 1 h old) |
| S7 | **DMs closed:** one persona turns off DMs from server members, then feed an incident | 10 min | That delivery ends `FAILED_DM_CLOSED`; others are unaffected; no retry storm |
| S8 | **Volume:** `live_feed.py corpus --limit 200 --interval 3` (about 10 min) | 15 min | Each persona gets few DMs, and they look right to that person (target: ≤ 15 % of messages pushed). Collect *Useful / Not useful* clicks |
| S9 | **Digest:** demo app running across the members' chosen digest time | 1 day | One digest per member at their local time, without deleted or no-longer-visible items |
| S10 | **Own rules:** `/attention rules` → Add a rule (e.g. words `build failed`, channel #qa, notify right away); then right-click a message → *Alert me like this*; then *Describe in words…* with `alert me when "deploy failed" in #qa` | 15 min | The form opens prefilled; saved rules show in the list; a matching message in #qa sends a DM whose *Why* says “your rule …”; a NEVER rule silences a matching message |
| S11 | **Server topics:** `/admin topics action:add or update name:qa words:staging, test env`; a member picks it in `/attention topics` (last two menus) | 10 min | A message mentioning *staging* reaches that member with reason *topic qa* |
| S12 | **QA/prod sharing:** a member with role QA who can't open #prod follows incidents. Post `prod is down, checkout failing` in #prod → nothing. Run `/admin share action:add channel:#prod role:@QA`, post again | 15 min | Second time the QA member gets a DM *Incident reported in #prod*, with no message text and no *Open message* button; a calm message in #prod sends nothing; `/admin share action:remove` stops it |

## 6. Next steps worth building (not done)

1. **Automated live smoke test.** A nightly job runs `live_feed.py scenes` against a dedicated test server and then asserts on the `decision` and `delivery_outbox` tables, not on DMs. `SENT` means Discord accepted the DM. This needs no user automation and catches regressions in Discord-facing code that the mocked suite can't.
2. **Live accuracy report.** Feed the corpus (whose messages are labelled), then compare live decisions with the labels using the scoring in `CorpusPipelineTests`. This measures the real Discord path end to end.
3. **Pilot with real people,** only after the [policy checklist](policy-checklist.md) is complete. Real conversations are messier than the synthetic corpus; plan a tuning round on the development set from what pilot members mark *Not useful*.

## 7. Rules for the test server

- Synthetic messages only; no real personal data in the test server.
- Only consenting test accounts take part; the bot is installed only in servers whose owners agreed (DEV-07).
- Never use a real secret in a test message, even to check redaction: use made-up values (the redaction tests do).
- Tokens, `CONTENT_KEY` and webhook URLs are secrets: never commit or paste them. `live-feed.local.json` is git-ignored.
- Keep the feed at ≤ 1 message per second per channel. The script defaults to one message every 3 s.
- Delete webhooks you no longer use (*Integrations → Webhooks*).

## Session log

| Date | App / commit | Sessions | Result | Notes |
|---|---|---|---|---|
| | | | | |
