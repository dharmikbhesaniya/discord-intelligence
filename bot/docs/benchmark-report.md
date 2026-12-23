# Benchmark report (M8)

Date: 2026-12-06. Machine: MacBook (Apple silicon, 10 CPUs), Java 21.0.7, PostgreSQL 17 in Docker (Testcontainers). Raw results: [benchmarks/](benchmarks/).

## 1. Method

`LoadTests` (tag `load`, excluded from the normal build) runs the real pipeline: ingestion, journal, understanding, decision table, outbox and dispatcher, on a real PostgreSQL database. Only Discord is replaced: a fake DM sender takes **150 ms per DM** (a realistic REST round trip) and the dispatcher keeps its production limits (**30 DMs/s globally, one DM per member per 5 s**).

Messages are the `CREATE` rows of the 1,000-message corpus, posted in a loop with fresh ids into the fixture server (5 opted-in personas):

1. **Sustained:** 100 messages/s for 60 s (6,000 messages).
2. **Burst:** 300 messages/s for 10 s (3,000 messages), 3× the target.
3. **Fan-out:** one critical outage relevant to 190 extra opted-in members (just under the 200-member candidate cap, see R3 in the [security review](security-review.md)).

```bash
./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none -Dload.fanout=190                    # 70 s run
./mvnw test -Dtest=LoadTests -Dsurefire.excludedGroups=none -Dload.seconds=3600 -Dload.fanout=150 # 1 h soak
```

## 2. Results against the plan's targets (final code)

| Target | Measured | Verdict |
|---|---|---|
| p95 decision ≤ 100 ms (message stored → decisions written) | **p50 2 ms · p95 5 ms · p99 58 ms** · max 122 ms (10,481 messages) | ✅ |
| First DM to a member ≤ 2 s | **p50 314 ms · max 328 ms** | ✅ |
| 100 messages/s sustained | 100.0/s achieved, backlog never above 1 message | ✅ |
| 3× burst bounded | 300.1/s achieved, backlog never above 1, drained 205 ms after the burst | ✅ |
| Nothing lost | 0 unprocessed at the end; every IMMEDIATE decision has an outbox row | ✅ |
| 1 h soak, memory stable | heap and RSS flat for 60 minutes, 0 lost (§3) | ✅ |
| Fan-out to many members | 190 of 190 DMs sent; last one after **6.5 s** (p50 3.3 s) — set by the 30/s global limit, not by processing | ✅ by design |

Decisions in the 70 s run: 5,416 digest, 2,672 inbox, 1,993 suppress, 400 immediate (≈ 4 % of member decisions pushed).

### Several urgent messages for the same member (incident storm, P59)

The replay sends about 3 push-worthy messages per second to the same 4 personas, far more than a real member gets. The bot still sends each member **at most one DM per 5 s** (anti-spam control T9). Since P59, a member's other queued urgent items go out **in the same DM** ("Also urgent (3 more)", up to 5 extra items per DM, each with its own link) instead of waiting their turn one by one.

| Same 70 s run | Before P59 | With P59 |
|---|---|---|
| Items delivered | 239 | **393** |
| DMs sent | 239 | **236** |
| Item latency p50 / p95 / max | 3.3 s / 12.5 s / **67 s** | 3.5 s / 7.5 s / **12.2 s** |
| Cancelled because the incident was resolved before sending (V-DEC-10) | 82 | 4 |
| Still queued when the run stopped | 79 | 3 |

Of the 236 DMs, 190 are the fan-out (one per member). The 4 storm personas got 46 DMs carrying 203 items. The remaining latency comes from the 5 s gap and the 30/s global limit. Raw results: [load-60s-combined-dms](benchmarks/2026-12-06-load-60s-combined-dms.json).

## 3. One-hour soak

Run 13:29–14:30 UTC: 100 messages/s for 3,600 s (360,000 messages) plus the 300/s burst and a 150-member fan-out. This run used the code from just before the final accuracy changes (classifier and decision refinements). Those changes affect which members get what, not the pipeline's memory or threading, and the 70 s run above was repeated on the final code.

| | Value |
|---|---|
| Messages | 363,000 (100.0/s and 300.1/s achieved) |
| Decisions | 393,644 · p50 2 ms · p95 **4 ms** · p99 6 ms · max 323 ms |
| Max backlog | 4 messages (sustained), 2 (burst); 0 at the end, drained in 203 ms |
| Heap used, per minute | 43–90 MiB; first 10 min avg 64 MiB, last 10 min avg 65 MiB → **no growth** |
| Process RSS | 336 MiB at start (JIT warm-up), then 158–192 MiB; last 10 min avg 176 MiB |
| Heap after full GC at the end | 41 MiB |
| Fan-out | 150 / 150 sent, last after 5.3 s |
| Outbox | 192 sent, nothing failed or stuck |
| CPU | 448 CPU-seconds in 61 min ≈ 0.12 cores on average |

Process figures include the JUnit/Spring test runtime and the Testcontainers client, so the bot alone uses less.

## 4. Accuracy (from the automated tests)

| Measure | Result | Test |
|---|---|---|
| Decision contract | 51/51 golden cases in Java and in the Python reference | `GoldenDecisionTests`, `tools/check_contracts.py` |
| Understanding, held-out (40 cases) | type 38 · topics 38 · urgency 31 · actionability 33 | `GoldenUnderstandingTests` |
| Understanding, development set (106 cases) | 100 % · 100 % · 80 % · 95 % | `DevSetTests` |
| Need-to-know reached (corpus) | **94.5 %** | `CorpusPipelineTests` |
| Push precision vs keyword bot | **0.902 vs 0.515** | `CorpusPipelineTests` (gate 8) |
| Urgent recall vs keyword bot | **0.936 vs 0.795** | `CorpusPipelineTests` (gate 8) |
| Unauthorized candidates / DMs | **0** | corpus hard rules, permission tests |

The held-out golden set was not used for tuning; rules were tuned on the separate development set (`contracts/dev/understanding-dev.json`), and the held-out numbers are what to expect on new messages of the same style. Real Discord conversations will be messier than the synthetic corpus; measure again on a live test server (see [live-testing.md](live-testing.md)).

## 4b. Meaning matching of topics (DEV-30, 2026-12-23)
A frozen synthetic held-out set (`contracts/semantic/topic-meaning.json`: 93 cases; 72 about one topic **without its lexicon words**, either the same word in another form or misspelled, or other words entirely; 24 unrelated; split *tune* / *holdout*). Plus the 960 corpus messages, to count false matches. Threshold for embeddings chosen on *tune* only.

| Holdout (61 synthetic cases) | Rules (today) | Rules + local fuzzy | OpenAI embeddings | Rules + embeddings |
|---|---|---|---|---|
| F1 | 0.226 | 0.395 | **0.690** | 0.650 |
| Recall: same word, other form or typo (15) | 0.267 | 0.933 | 0.933 | 0.933 |
| Recall: other words (30) | 0.100 | 0.100 | **0.867** | 0.867 |
| Unrelated chat matched (of 16) | 1 | 4 | 1 | 2 |
| Corpus messages given a topic their labels lack (of 960) | 305 | 455 | 522 | 661 |

Embeddings: `text-embedding-3-small`, threshold 0.27, top 2 topics, 12,467 tokens (well under a cent), synthetic text only. The corpus labels are incomplete (the rules already "miss" the labels on 305 messages), so that row counts *added* topics, not proven errors. Jev couldn't be measured (key rejected). Raw: [local](benchmarks/2026-12-23-semantic-local.json), [embeddings](benchmarks/2026-12-23-semantic-embeddings.json). Decision: neither is adopted (see the project report, DEV-30).

## 5. History

| Run | Code | Decision p95 | First DM max | Fan-out | Raw |
|---|---|---|---|---|---|
| 13:23 UTC | before the concurrent dispatcher fix and accuracy work | 5 ms | 297 ms | 198/200 (cap), 60 s wait | [load-60s-burst-fanout](benchmarks/2026-12-06-load-60s-burst-fanout.json) |
| 13:29–14:30 UTC | concurrent dispatcher, before accuracy work | 4 ms | 294 ms | 150/150 in 5.3 s | [soak-1h](benchmarks/2026-12-06-soak-1h.json) |
| 14:32 UTC | final accuracy work, before P59 | 5 ms | 327 ms | 190/190 in 6.5 s | [load-60s-final](benchmarks/2026-12-06-load-60s-final.json) |
| 14:45 UTC | **final, with combined DMs (P59)** | 5 ms | 328 ms | 190/190 in 6.5 s | [load-60s-combined-dms](benchmarks/2026-12-06-load-60s-combined-dms.json) |

## 6. Limits of these numbers

- One laptop; database in Docker on the same machine. A managed database adds network latency per query (a few ms).
- Discord is faked. Real gateway delivery and DM delivery add Discord's own latency, and Discord may return 429s; the dispatcher's backoff is covered by `ChaosTests.rateLimitStormBacksOffInsteadOfSpinning`.
- 5 personas + 190 fan-out members. Servers with thousands of opted-in members are untested; the candidate cap (200) and the 30/s global limit set the ceiling.
- In-memory limits assume one bot process (R4).
