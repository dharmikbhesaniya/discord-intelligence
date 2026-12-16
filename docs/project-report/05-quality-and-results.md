# 5. Quality and results

All numbers are from real runs. The date of each measurement is given.

## 5.1 Automated tests (2026-12-16)

- **289 tests, 0 failures, 1 skipped.** The skipped one compares against the real AI model and needs an API key. (Earlier runs: 283 and 276 earlier on 2026-12-16, 273 on 2026-12-14, 269 on 2026-12-11.)
- **Database:** the tests run on a real PostgreSQL database (Testcontainers). Only Discord is replaced, at the edges.
- **Mutation-checked:** key safety controls were checked by deliberately breaking them and confirming that a test fails. Examples: the urgent-only rule for shared alerts, combining queued DMs, access re-checks, encryption.
- **Contract checker:** passes (schemas, policy, 39 golden decision cases reproduced in Python, 1,000-message corpus).
- **Promtool:** validates the Prometheus config and the 8 alert rules, and unit-tests the bot-down alert (2026-12-16, management port 8081).
- **Web (2026-12-16):** the committed website bundle is byte-identical to a fresh build of `bot/web-ui`; `npm audit` finds 0 vulnerabilities (runtime and build dependencies).
- **Packaged-app smoke test (2026-12-16, demo mode):** website 200 on the main port, metrics **404** there; health UP and 17 bot metric series on the management port; sign-in without the security header 403; admin page as a member 403; change without the header 403; member inbox 2 items; sign-out 204. Starting with dev sign-in on and Discord enabled exits with the guard's message.

## 5.2 Coverage of the plan

| Plan item | Result |
|---|---|
| Application flows F1–F16 | 16/16 implemented and tested |
| Validation checks (76) | **74 implemented and tested**; 2 deliberately deferred (regex rules, person rules) |
| Acceptance gates 1–10 | 10/10 |
| Review findings P1–P64 | all addressed (the few product decisions still open are listed in [chapter 6](06-pros-cons-risks.md)) |

Item-by-item evidence: [implementation audit](../plan/implementation-audit.md).

## 5.3 Accuracy (synthetic data; updated 2026-12-16)

| Measure | Result |
|---|---|
| Kind of message, held-out golden set (40) | 38/40 correct |
| Topics, held-out | 38/40 |
| Urgency, held-out | **33/40** (31/40 on 2026-12-06) |
| Actionability, held-out | 33/40 |
| Development set (106) | 100 % / 100 % / **82 %** / 95 % (urgency 80 % on 2026-12-06) |
| Challenge set, tune (26 tricky phrasings) | **26/26** (18/26 before the context rules) |
| Challenge set, holdout (20), first measurement after tuning | **15/20** (7/20 before); 20/20 after the fixes it then guided, so no longer a clean measure |
| Challenge set, fresh holdout2 (14, written later) | **11/14**: the honest estimate for new phrasings |
| Need-to-know reached (1,000-message corpus) | **94.5 %** |
| Push precision vs a keyword bot | **0.902 vs 0.515** |
| Urgent recall vs a keyword bot | **0.936 vs 0.795** |
| Messages worth a push | 4.5 % |
| Messages shown to someone who can't see the channel | **0** |

**Caveat:** the corpus is synthetic. Real conversations are messier, so accuracy should be re-measured on a real server.

**Corpus after the context rules (2026-12-16):** reach 94.5 %, gate precision 0.902 and urgent recall 0.936, all unchanged. Pushes after throttling are 34/35 correct (35/36 before): the synthetic corpus reuses identical template text across channels within an hour (20 such pairs), which the bot now treats as one cross-posted event.

**Remaining misses on holdout2** (not tuned against):
- an impersonation scam rated MEDIUM instead of HIGH;
- a thank-you for fixing yesterday's outage rated MEDIUM instead of LOW;
- *"ignore this, testing the bot: production database is down"* rated HIGH.

## 5.4 Performance (laptop, 10 CPUs, PostgreSQL in Docker)

| Measure | Result | Target |
|---|---|---|
| Decision time p95 (100 messages/s) | **5 ms** (p99 58 ms) | ≤ 100 ms |
| First DM to a member | **≤ 328 ms** | ≤ 2 s |
| Sustained load | 100 messages/s, backlog ≤ 1 | 100/s |
| 3× burst | 300 messages/s, backlog ≤ 1, drained in 205 ms | bounded |
| 1-hour soak | 363,000 messages; heap flat (avg 64 → 65 MiB); nothing lost | stable |
| Fan-out | 190 members DM'd in 6.5 s (set by the 30/s limit) | — |
| Incident storm (P59) | worst item wait **12.2 s** (was 67 s); 393 items in 236 DMs | — |

Details: [benchmark report](../../bot/docs/benchmark-report.md).

## 5.5 Live results on Discord (2026-12-07)

| Check | Result |
|---|---|
| Bot online, commands registered | ✅ 4 commands (`/admin`, `/attention`, *Track this*, *Alert me like this*) |
| Message in an included channel | DM in **2.7 s** (first DM, includes opening the DM channel); decision in 38 ms |
| Message in a channel never selected (all-channels mode) | DM in **1.2 s**; decision in 24 ms |
| Reverse direction (the other account) | DM in **1.8 s** |
| Own message | correctly **not** notified |
| Message in a channel outside the scope | correctly ignored |
| Errors / warnings in logs | none |
| Prometheus | scraping; 8 rules loaded; none firing |

Not yet run live, waiting on the tester: the button tests (Why, Not useful → Apply), the 103 manual scenarios, own rules, server topics and sharing.

## 5.6 Security checks (2026-12-06)

- Software bill of materials (SBOM): 99 components. Vulnerability scan (OSV): **no known vulnerabilities**.
- Licences: mostly Apache-2.0. One LGPL-2.1 library (trove4j, used by JDA) is fine for running as a service.
- Container: distroless, non-root (uid 65532), no shell.
