# Attention Bot (external Discord bot — Track A)

Tells each opted-in member about the messages that matter **to them**, in the channels the server allows and the member can see. Design: [bot technical blueprint](../docs/plan/bot-technical-blueprint.md). Scoring spec: [plan README §4](../docs/plan/README.md#4-canonical-scoring-spec-policy_version--1).

## Status

| Milestone | State |
|---|---|
| **M0 — Contracts & data** | **done**: policy, schemas, lexicons, test guild, 33 golden decision cases, 40 golden understanding cases, 1,000-row synthetic corpus, checker, policy checklist (Discord questions still open) |
| **M1 — Skeleton** | **code done, 13 tests passing**: Java 21, Spring Boot 4.2, JDA 6.7, Spring Modulith; JDA connection with the planned intents, fail-fast on missing/invalid token or disallowed intents, `/admin status`, health/readiness endpoints. **Exit criterion (bot online in your test server) needs your Discord token** — see below |
| M2–M9 | not started |

## Layout

```
bot/
 ├─ pom.xml, mvnw     Maven build (wrapper: no global Maven needed)
 ├─ src/main/java/app/attention/
 │   ├─ discordadapter/   JDA connection, intents, command routing, health, fail-fast
 │   └─ guild/            /admin commands
 ├─ src/test/java/…       modularity, startup/health, config validation, commands
 ├─ contracts/   language-neutral source of truth (see contracts/README.md)
 ├─ tools/       generate_corpus.py, check_contracts.py (Python 3, standard library only)
 └─ docs/        policy-checklist.md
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
./mvnw verify                                   # compile + all tests
java -jar target/attention-bot-0.1.0-SNAPSHOT.jar --attention.discord.enabled=false   # run without Discord
curl localhost:8080/actuator/health/readiness
```

## Connect it to your private test server (one-time, done by you)

1. [Discord Developer Portal](https://discord.com/developers/applications) → **New Application** (a name without "Discord", e.g. "Attention Bot Dev").
2. **Bot** tab → **Reset Token** → copy it. Treat it like a password; never paste it in chat or commit it.
3. **Bot** tab → *Privileged Gateway Intents* → enable **Server Members Intent** and **Message Content Intent** (allowed without review under 100 servers).
4. Create a private test server you own (synthetic data only — see the policy checklist).
5. Invite the bot with exactly the planned permissions (View Channels + Read Message History = `66560`):
   `https://discord.com/oauth2/authorize?client_id=<APPLICATION_ID>&scope=bot+applications.commands&permissions=66560`
6. Run it:
   ```bash
   export DISCORD_BOT_TOKEN='<your token>'
   export JAVA_HOME=$(/usr/libexec/java_home -v 21)
   cd bot && ./mvnw spring-boot:run
   ```
7. In your server, type `/admin status`. You should get a private reply with ping, server count and uptime. `curl localhost:8080/actuator/health/readiness` should say `UP`.

If the token is wrong the bot stops with "The provided token is invalid!". If the intents aren't enabled it stops with a hint naming the switches in step 3.

## Before going beyond the test server

- Decide the naming open question: `/attention …` vs `/setup`, `/rules`… ([review-findings](../docs/plan/review-findings.md)).
- Work through [docs/policy-checklist.md](docs/policy-checklist.md) section B.
