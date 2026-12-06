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
| p95 decision ≤ 100 ms (message stored → decisions written) | **p50 2 ms · p95 5 ms · p99 62 ms** · max 123 ms (10,481 messages) | ✅ |
| First DM to a member ≤ 2 s | **p50 313 ms · max 327 ms** | ✅ |
| 100 messages/s sustained | 100.0/s achieved, backlog never above 1 message | ✅ |
| 3× burst bounded | 300.1/s achieved, backlog never above 1, drained 206 ms after the burst | ✅ |
| Nothing lost | 0 unprocessed at the end; every IMMEDIATE decision has an outbox row | ✅ |
| 1 h soak, memory stable | heap and RSS flat for 60 minutes, 0 lost (§3) | ✅ |
| Fan-out to many members | 190 of 190 DMs sent; last one after **6.5 s** (p50 3.3 s) — set by the 30/s global limit, not by processing | ✅ by design |

Decisions in the 70 s run: 5,416 digest, 2,672 inbox, 1,993 suppress, 400 immediate (≈ 4 % of member decisions pushed).

### Later DMs to the same member

Over all 239 DMs sent, latency is p50 3.3 s, p95 12.5 s, max 67 s. This is **not processing time**: the replay fires about 3 push-worthy messages per second at the same 4 personas, and the bot deliberately sends each member at most one DM per 5 s (anti-spam control T9). The rest wait their turn:

- 82 queued DMs were **cancelled because the incident was marked resolved before they left** (`RESOLVED_BEFORE_SEND`, V-DEC-10).
- 79 were still queued when the run stopped (they would go out at one per member per 5 s).

A real member will not get dozens of genuinely urgent messages per minute, but if it happens (an incident storm), the queue grows. **Recommended follow-up (P59):** when a member has more than one urgent DM waiting, send one combined DM ("3 more urgent updates") instead of a queue. This is a product change, not done here.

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
| Decision contract | 39/39 golden cases in Java and in the Python reference | `GoldenDecisionTests`, `tools/check_contracts.py` |
| Understanding, held-out (40 cases) | type 38 · topics 38 · urgency 31 · actionability 33 | `GoldenUnderstandingTests` |
| Understanding, development set (106 cases) | 100 % · 100 % · 80 % · 95 % | `DevSetTests` |
| Need-to-know reached (corpus) | **94.5 %** | `CorpusPipelineTests` |
| Push precision vs keyword bot | **0.902 vs 0.515** | `CorpusPipelineTests` (gate 8) |
| Urgent recall vs keyword bot | **0.936 vs 0.795** | `CorpusPipelineTests` (gate 8) |
| Unauthorized candidates / DMs | **0** | corpus hard rules, permission tests |

The held-out golden set was not used for tuning; rules were tuned on the separate development set (`contracts/dev/understanding-dev.json`), and the held-out numbers are what to expect on new messages of the same style. Real Discord conversations will be messier than the synthetic corpus; measure again on a live test server (see [live-testing.md](live-testing.md)).

## 5. History

| Run | Code | Decision p95 | First DM max | Fan-out | Raw |
|---|---|---|---|---|---|
| 13:23 UTC | before the concurrent dispatcher fix and accuracy work | 5 ms | 297 ms | 198/200 (cap), 60 s wait | [load-60s-burst-fanout](benchmarks/2026-12-06-load-60s-burst-fanout.json) |
| 13:29–14:30 UTC | concurrent dispatcher, before accuracy work | 4 ms | 294 ms | 150/150 in 5.3 s | [soak-1h](benchmarks/2026-12-06-soak-1h.json) |
| 14:32 UTC | **final** | 5 ms | 327 ms | 190/190 in 6.5 s | [load-60s-final](benchmarks/2026-12-06-load-60s-final.json) |

## 6. Limits of these numbers

- One laptop; database in Docker on the same machine. A managed database adds network latency per query (a few ms).
- Discord is faked. Real gateway delivery and DM delivery add Discord's own latency, and Discord may return 429s; the dispatcher's backoff is covered by `ChaosTests.rateLimitStormBacksOffInsteadOfSpinning`.
- 5 personas + 190 fan-out members. Servers with thousands of opted-in members are untested; the candidate cap (200) and the 30/s global limit set the ceiling.
- In-memory limits assume one bot process (R4).
