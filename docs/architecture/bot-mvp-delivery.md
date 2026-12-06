# External bot — MVP / proof-of-concept delivery plan

Status: architecture and build plan, not implemented. Keep independently deployable from the [Phoenix-aligned native proposal](phoenix-native-performance.md). This is a real Discord application, not a modified client.

## Runtime decision (proposed ADR)

Retain the previously agreed Java 21 / Spring Boot / JDA baseline for fast end-to-end delivery and reproducibility. Evaluate a small equivalent Rust/Tokio/Twilight vertical slice as a challenger, using identical fixtures, feature scope, I/O, permission checks, rate limiting and storage. Select Rust if measured resource/cost gains justify development, correctness and operational trade-offs. Do not build two full bots or silently change the earlier Java decision. A language-independent JSON/Protobuf contract and golden test vectors enable native reuse without JNI, extra RPC or shared runtime dependencies.

| Option | Advantages | Risks |
|---|---|---|
| Java 21 + JDA + Spring Boot | Prior project decision, mature SDK, familiarity, quick MVP | JVM footprint and startup; measure heap and native memory; avoid excessive starter dependencies |
| Rust + Tokio + Twilight | Potentially lean binary, granular gateway/HTTP components, bounded async | More engineering time and Rust integration complexity; benchmark, not assume |
| Java native image | Possible footprint/startup improvement | Reflection, JDA/library compatibility and build/debug complexity; optional spike only |

## Minimal deployed topology

```mermaid
flowchart TD
 D[Discord Gateway and interactions] --> A[Bot adapter]
 A --> Q[Bounded durable event journal]
 Q --> R[Explicit rule and candidate engine]
 R --> P[Permission and consent validator]
 P --> I[Optional approved inference adapter]
 I --> E[Deterministic attention policy]
 E --> O[Transactional delivery outbox]
 O --> T[Rate limited Discord REST delivery]
 T --> D
 A --> S[(PostgreSQL profiles rules and decisions)]
 E --> S
 S --> O
```

One deployable modular process plus PostgreSQL; Redis optional only when data demonstrates cache/distributed coordination need. No Kafka, Kubernetes, vector DB or full ML serving stack needed for the initial demo. Use durable event journal/outbox, bounded processing, idempotency by source revision and recipient, retry jitter, rate limit handling, DLQ/reconciliation. Keep bot credentials in secret storage, not logs; test with private approved guild and synthetic fixtures.

## MVP scope and user flow

1. Admin installs bot with minimum permissions; server chooses allowed channels and enables explicit use cases.
2. Individual member opts in through /setup; configures categories (meeting, hackathon, deadline, task, announcement), channel scope, thresholds, quiet hours and delivery mode through commands/buttons or private interactions.
3. Authorized source events enter the engine only with required intents and approval. If ambient content access is unavailable, use explicit message context commands, mentions or submitted announcements; demo with synthetic event replay.
4. Rule matching creates bounded candidates from explicit subscriptions. Check current bot and recipient access before processing/disclosure; an inferred graph is not required.
5. Rule-only baseline classifies significance; optional Jev adapter may return validated structured signals only after policy/data transfer approval. Model output never grants permission or executes message instructions; uncertain cases defer or abstain.
6. Policy outputs suppress, inbox/digest or alert. Recheck permissions, deduplicate revisions, respect delivery settings, send minimal source references; blocked DMs fall back to explicit interaction-based retrieval.
7. /inbox or /digest revalidates access; /pause, /rules, /preferences and /forget control processing. Source edits/deletions and permission changes cancel stale deliveries. Explicit corrections update configured rules; no unapproved profiling/training on API data.

## Implementation modules and sequence

```mermaid
flowchart LR
 A[Contract and golden fixtures] --> B[Discord adapter and settings]
 B --> C[Persistence journal and permission tests]
 C --> D[Rules candidate and decision]
 D --> E[Outbox inbox and revocation]
 E --> F[Optional inference]
 F --> G[Benchmarks and security review]
 G --> H[Demo and submission]
```

Proposed Java modules: discord-adapter, identity-and-consent, attention-profile, events, rules, authorization, candidates, inference-spi, attention-policy, delivery, observability (the [bot blueprint](../plan/bot-technical-blueprint.md#3-pieces--the-11-modules) uses a finer split with a name mapping — decided 2026-12-06: the blueprint's names are used). Keep pure decision logic testable without Discord. Define contracts first and pin SDK/dependencies. Implement explicit rule schema, source revision, policy version, decision/reason code and idempotency keys. Provide migration scripts, Compose environment, example config without secrets, local synthetic replay CLI, CI tests and README.

## POC acceptance and runtime comparison

Benchmark Java and Rust challenger on same fixed hardware and synthetic workload; measure process RSS and heap/native allocation, compressed image and binary/JAR size, cold start to ready, p50/p95/p99 decision latency, throughput per core, CPU seconds per 1k events, peak memory under bursts, queue age, database write load and cost per useful alert. Report JVM warmup, release settings, concurrency, storage/network conditions and variance. Do not benchmark real Discord traffic without approval. Starting engineering hypothesis: 100 synthetic source events/sec sustained on a 2-vCPU/2-GiB test environment, p95 rule-only processing <= 100 ms excluding external calls and network, bounded backlog under 3x burst, stable memory over a 1h soak. These are proposed test targets, not measured performance. Report full-system footprint including Postgres separately from process footprint.

Functional gates: two opted-in users receive different authorized decisions for the same event; unconfigured user gets none; cross-channel unauthorized user gets none; duplicates and edits do not generate stale alerts; role revoke and source delete suppress pending and read-time results; model timeout degrades safely; Discord rate limits respected; explicit preferences honored; deletion/opt-out tested. Evaluate precision, urgent recall, notification volume and user usefulness against simple keyword matching. No claim of Discord-scale throughput based on POC.

Policy gate: [Discord Developer Policy](https://support-dev.discord.com/hc/en-us/articles/8563934450327-Discord-Developer-Policy), [updated requirements for apps](https://discord.com/blog/updated-requirements-to-how-apps-access-data-in-servers), and [library](../library/references.md#blocking-policy-gate--external-bot) apply. Use synthetic evaluation and independently licensed data. No API-data profiling, unauthorized scraping or AI/ML training on API message content without express permission; review external inference terms and data minimization. User consent alone is insufficient.

## Submission package

- Deployable bot with reproducible setup, limited-permission install guide and sample scenarios.
- Demo script/video: configuration, different outcomes for two users, urgent event, quiet hours, permission revocation, model outage.
- Architecture diagrams, decision contracts, ADRs, code and dependency/license inventory, tests and benchmark report with environment and raw results.
- Native feature design, independent integration plan and client efficiency evidence; identify what bot demonstrates and what requires Discord internal access.
- Market/problem validation, user feedback, risk register, cost assumptions and prioritized native MVP roadmap.

Do not claim the bot is already built or accepted. No native client implementation is required to prove the external bot.
