# Contracts (language-neutral)

The single source of truth that every implementation (Java bot, optional Rust challenger) must match. Nothing here depends on a programming language.

| Path | What it is | Who writes it |
|---|---|---|
| `policy/policy-v1.json` | Scoring weights, thresholds, decision-table parameters (mirrors [plan README §4](../../docs/plan/README.md#4-canonical-scoring-spec-policy_version--1)) | humans |
| `schemas/*.schema.json` | JSON Schemas: `source-event/1`, `event-signals/1`, `decision/1`, plus the two golden-case formats | humans |
| `lexicon/*.json` | Default topics, event-type cues, urgency/actionability terms for the rule-only classifier; `context.json`: negation, past events, hypotheticals, planned work, jokes, injection, suspected incidents | humans |
| `fixtures/guild.json` | Fictional test guild: 9 channels, 5 roles, 5 opted-in personas with profiles, 2 members who are not enrolled | humans |
| `golden/decision-cases.json` | 39 hand-computed decision-table cases (policy v2); every outcome and reason code is covered | humans |
| `golden/understanding-cases.json` | 40 hand-labeled messages → expected event type, topics, urgency/actionability bands (incl. adversarial jokes and prompt injection) | humans |
| `dev/understanding-dev.json` | 106 development messages the lexicons are tuned on | humans |
| `challenge/understanding-challenge.json` | 60 tricky phrasings (negation, past events, hypotheticals, live-status questions, jokes, injection, active threats, time pressure), labeled before tuning; `tune`, `holdout` and a fresh `holdout2` split | humans |
| `corpus/templates.json` | Hand-written message templates with intent labels | humans |
| `corpus/corpus.jsonl` | 1,000 rows (960 creates, 25 edits, 15 deletes) generated from the templates | `tools/generate_corpus.py` |

## Rules

- **Never edit `corpus.jsonl` by hand.** Change the templates, then regenerate. Generation is deterministic (fixed seed).
- **Golden expected values are written by hand**, not copied from an implementation. If an implementation disagrees, find out which is wrong; don't just update the expectation.
- Changing scoring behaviour = new `policy_version` + updated golden cases + a note in the plan README.
- Scores are computed in decimal arithmetic and rounded **HALF_UP to 3 decimals** before comparing with thresholds (Java `BigDecimal`, Python `Decimal`). Never compare raw floats.
- All data is synthetic. Don't add real Discord messages, names or ids.

## Labels in the corpus

`need_to_know` lists personas who should be told about a message, according to the template author's intent. The generator then removes anyone who isn't opted in, can't view the channel, or wrote the message, and empties it for excluded channels. It is the evaluation target for precision/recall (experiments E01–E05), not the expected bot outcome. The bot may still route a need-to-know message to DIGEST or SUPPRESS (for example, a duplicate of a native @mention).
