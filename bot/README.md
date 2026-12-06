# Attention Bot (external Discord bot — Track A)

Tells each opted-in member about the messages that matter **to them**, in the channels the server allows and the member can see. Design: [bot technical blueprint](../docs/plan/bot-technical-blueprint.md). Scoring spec: [plan README §4](../docs/plan/README.md#4-canonical-scoring-spec-policy_version--1).

## Status

| Milestone | State |
|---|---|
| **M0 — Contracts & data** | **done**: policy, schemas, lexicons, test guild, 33 golden decision cases, 40 golden understanding cases, 1,000-row synthetic corpus, checker, policy checklist (Discord questions still open) |
| M1 — Skeleton (Java 21, Spring Boot, JDA) | not started; needs JDK 21 and Maven (this machine has JDK 17, no Maven) |
| M2–M9 | not started |

## Layout

```
bot/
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

## Before M1

- Install JDK 21 and Maven (or use the Maven wrapper once the project exists).
- Decide the naming open question: `/attention …` vs `/setup`, `/rules`… ([review-findings](../docs/plan/review-findings.md)).
- Create the Discord application in the Developer Portal for the private test guild only; keep the token out of the repo.
- Work through [docs/policy-checklist.md](docs/policy-checklist.md) section B before any non-test server.
