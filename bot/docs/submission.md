# Submission package (M9)

Everything a reviewer needs, in reading order. Status as of 2026-12-06.

## 1. What it is

An external Discord bot that tells each opted-in member about the messages that matter **to them**, only from channels the server includes and the member can see, and stays quiet otherwise. Rules decide; an optional AI model helps only when rules are unsure and the server admin turned it on.

## 2. Read

| Document | What it answers |
|---|---|
| [bot/README.md](../README.md) | status per milestone, how to build, run, connect to a server |
| [Plan README](../../docs/plan/README.md) | product plan and canonical scoring spec |
| [Bot technical blueprint](../../docs/plan/bot-technical-blueprint.md) | architecture, flows F1–F16, validation catalogue, acceptance gates |
| [Implementation audit](../../docs/plan/implementation-audit.md) | plan vs. code, item by item, with the test that proves each |
| [Benchmark report](benchmark-report.md) | latency, throughput, soak, fan-out, accuracy |
| [Security review](security-review.md) | threats and controls, accepted risks, SBOM and licences |
| [Demo script](demo-script.md) | the live demo, every outcome backed by `DemoScriptTests` |
| [Live test scenarios](live-test-scenarios.md) | 100+ numbered manual cases: permissions, server and member settings, rules, lifecycle, buttons |
| [Live testing on Discord](live-testing.md) | how to test on a real server: setup, webhook feed (`tools/live_feed.py`), sessions S1–S9 |
| [Policy checklist](policy-checklist.md) | Discord and AI-vendor questions still open |
| [Live permission checklist](live-permission-checklist.md) | checks that need a real Discord server |

## 3. Verify it yourself

```bash
cd bot
export JAVA_HOME=$(/usr/libexec/java_home -v 21)    # any Java 21
python3 tools/check_contracts.py                     # contracts + Python reference of the decision table
./mvnw test                                          # full suite (Docker needed for PostgreSQL)
./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none   # 70 s load run (optional)
docker compose --profile app --profile observability up -d   # bot + Prometheus (needs DISCORD_TOKEN, CONTENT_KEY)
```

## 4. Evidence summary

| Area | Result |
|---|---|
| Plan coverage | 16/16 flows, 73/76 validation checks (3 deferred by scope), 10/10 acceptance gates |
| Decision contract | Java and Python both reproduce all 51 golden decision cases |
| Understanding | held-out golden (40): type 38, topics 38, urgency 31, actionability 33; development set (106): 100 / 100 / 80 / 95 % |
| End-to-end accuracy | 1,000-message corpus: 94.5 % need-to-know reached; push precision 0.902 vs 0.515 for a keyword bot; urgent recall 0.936 vs 0.795 |
| Privacy & access | zero unauthorized candidates on the corpus; access rechecked at send and read; forget/removal leave zero rows |
| Performance | p95 decision 5 ms, first DM ≤ 328 ms at 100 msg/s; 1 h soak (363k messages) with flat memory; 190-member fan-out in 6.5 s; incident storm: queued urgent items combined, max wait 12 s (was 67 s) |
| Operations | Prometheus metrics, 8 alert rules, non-root distroless container, health checks |

## 5. Not done here (needs a person or a live server)

1. Demo video and live sessions on a real server: [live testing](live-testing.md), [demo script](demo-script.md).
2. [Live permission checklist](live-permission-checklist.md) (Discord's own role and overwrite calculation).
3. Real TypeSafe Jev comparison (`JevComparisonTests`, needs `TYPESAFE_API_KEY`).
4. Answers from Discord and TypeSafe ([policy checklist](policy-checklist.md)).
5. User interviews (experiment E09).
6. Product decision on the 200-member candidate cap (P48).
