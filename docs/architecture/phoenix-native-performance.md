# Phoenix-aligned native intelligence — performance architecture

Status: proposed design / ADR candidate, 2026-11-26. This is not Discord's private implementation or an approved integration. The external bot is a separate POC; see [bot delivery plan](bot-mvp-delivery.md).

## Public evidence and integration boundaries

Discord's [mobile engineering article](https://discord.com/blog/supercharging-discord-mobile-our-journey-to-a-faster-app) described migrating core stores and communication logic to Rust. [Project Phoenix demonstration](https://www.youtube.com/watch?v=zgdPbgWaobQ) and [InfoQ's November 2026 report](https://www.infoq.com/news/2026/11/discord-rust-rewrite-gpui-zed/) describe shared Rust application code, GPUI desktop rendering and native mobile views. Do not infer internal API contracts, production rollout dates, exact bindings or measured device performance. Reuse existing Discord services where possible; the proposal does not rebuild Discord itself.

## Architecture and execution ownership

```mermaid
flowchart TD
 M[Existing committed message events] --> Q[Bounded asynchronous intelligence stream]
 Q --> E[Rust event understanding and candidate retrieval]
 E --> A[Authoritative permission checks]
 A --> R[Light ranking and selective model inference]
 R --> D[Deterministic decision and delivery policy]
 D --> V[Versioned inbox projection]
 V --> G[Existing gateway and sync API]
 G --> C[Shared Rust client intelligence core]
 C --> P[GPUI desktop surface]
 C --> K[Android native surface]
 C --> S[iOS native surface]
 C --> W[Optional web adapter]
 C --> F[Explicit preferences and feedback]
 F --> D
```

Server: authoritative permissions, source/event lifecycle, eligible candidates, expensive inference, global ranking, durable inbox, push selection and revocation. Client: bounded local projection, incremental sync, presentation, local quiet hours and display suppression, explicit settings, reconciliation. Local policy can only suppress authorized items; it cannot grant access or override server denial. Mobile push remains server/OS controlled, not dependent on a continuously running local worker. Optional web/WASM and on-device inference require separate validation.

## Technology selection matrix

| Layer | Proposed choice | Alternative / decision gate |
|---|---|---|
| Native hot path | Rust stable, Tokio, bounded queues, typed domain structs | Existing Discord service language when integration or operational ownership outweighs measured benefit |
| Internal contracts | Protobuf / gRPC where appropriate; versioned event envelope | Existing Discord interfaces; do not add serialization or network hops solely for language purity |
| Client | Small Rust feature module; GPUI desktop; native Android/iOS surfaces | Existing client APIs first; UniFFI or existing FFI only after ABI/cancellation/lifecycle review |
| Event streaming | Reuse actual internal durable stream | Kafka-compatible reference simulator only; no assumption Discord uses Kafka here |
| Durable state | Reuse appropriate existing stores, partitioned inbox projection | ScyllaDB or other existing service store after workload study |
| Retrieval | Exact rules / indexed scopes then lexical, ANN only if justified | No global all-user scanning or unbounded vector index |
| Inference | Provider-neutral structured adapter, rules fallback, optional specialized model worker | Python for research/training if useful, not a mandatory hot-path runtime |
| Telemetry | Existing instrumentation or OpenTelemetry, sampled metadata only | Measure telemetry overhead |
| Build | Cargo lockfiles, feature gating, release/LTO and strip experiments | Optimize speed vs size separately; retain private debug symbols and reproducible builds |

## Client core boundaries and state contract

```mermaid
flowchart LR
 N[Versioned authorized deltas] --> T[Transport adapter]
 T --> S[Sync reducer and revision fencing]
 S --> C[Bounded per-account projection]
 C --> P[Pure presentation policy]
 P --> U[Platform UI adapter]
 X[Revocation or logout] --> S
 X --> C
 F[Explicit user settings] --> P
 F --> T
```

Envelope: account/tenant scope, opaque source reference, event revision, authorization epoch or invalidation token, decision version, reason codes, delivery class, expiry and cursor. Bind cached state to account and session; never treat cursor/epoch as an access credential. Snapshot + delta reconciliation detects gaps and stale data. On loss of authorization, remove affected local references and previews; on unknown current access offline, hide sensitive previews and require revalidation before opening. No raw bulk guild message cache. Invalidate on account switching/logout and use OS-protected storage if persistence is approved. Server checks before disclosure remain authoritative; push already delivered cannot be guaranteed recallable.

Keep platform bindings narrow: batched deltas, immutable view models, async cancellation, coarse calls, no UI-thread inference, no per-message FFI chatter, no Rust object lifetime leaking into UI. Avoid a second gateway solely for intelligence; reuse existing transport and client state framework where approved.

## Optimization strategy

- Observe once, normalize once, reuse shared permitted features. Candidate retrieval by scope/topic/rule index; cap work per event and per tenant. Heavy inference only for uncertain or high-value candidates.
- Avoid unnecessary copies, repeated JSON parsing, oversized object graphs and unbounded tasks. Use measured allocation/CPU profiles before pooling or unsafe optimizations. Prefer safe Rust; audit any unsafe/FFI.
- Bounded caches by bytes and TTL; partition/shard by appropriate source or user; coalesce edits; batch where latency permits; use backpressure, timeout and circuit-breaker policies.
- No new synchronous dependency in chat write path. Disable intelligence independently during pressure or incident.
- Client: lazy list virtualization, batched state updates, avoid polling and background wakeups, incremental sync, delta compression only when net benefit measured.
- Use dependency feature flags, multi-stage builds, nonroot minimal runtime images, signed artifacts, SBOM and reproducible release builds. Compare default release vs thin LTO/size profiles; do not strip observability indiscriminately.

## Proposed benchmark budgets — not measured results

| Metric | Starting hypothesis / test |
|---|---|
| Existing chat overhead | No synchronous inference/authorization dependency added to message-write critical path; measure p99 regression under comparable load |
| Native fast path | p95 internal processing <= 100 ms excluding external model calls, queue and network; tune against load |
| Alert latency | p95 <= 5 s for eligible urgent synthetic events under defined normal load; publish stage breakdown and degraded behavior |
| Client feature incremental memory | Aim <= 10 MiB steady state for 500 compact inbox items on reference device; include native allocations, not only managed heap |
| Client install size increment | Aim <= 2 MiB compressed per target ABI for feature code/assets excluding existing shared runtime; compare before/after builds |
| Startup and frame performance | No meaningful regression; measure cold/warm startup, scroll jank and frame percentiles on physical devices |
| Mobile energy/network | Compare background idle and active use against feature-off baseline; no periodic polling solely for intelligence |
| Security | Zero observed unauthorized disclosures in adversarial tests; fail closed and validate at delivery/read time |

Targets are provisional and must be adjusted using device classes, workload distribution, sample sizes and actual Discord constraints. These are incremental feature budgets, not claims about the whole Discord app. Measure desktop RSS, Android PSS/native allocations and iOS footprint separately; report APK/download/installed/container sizes separately. Run release builds, warmup, fixed hardware, repeated trials, confidence intervals and realistic bursts. Record false negatives, not just throughput. No guarantee Rust beats existing implementations.

## Roadmap and report impact

1. Specify canonical event/decision contracts and synthetic gold corpus with [shared design](shared-intelligence.md).
2. Build benchmarkable pure Rust rules/reducer prototype, then permission-safe backend simulator.
3. Build a standalone mock Phoenix integration surface only if it advances the submission; use synthetic data, not client modifications or user tokens.
4. Demonstrate delta sync, revocation, offline handling, measured memory/latency and architecture integration contract.
5. Map to original report chapters 26–42, 69–77, 98–105, 114–133, and 174–185. Add client ABI, performance and energy, incremental feature cost and migration decision records as subtopics without renumbering the [master index](../report/master-index.md).

The bot supplies evidence of usefulness and decision quality, not proof of native backend capacity or actual Phoenix integration. Native platform integration requires Discord engineering cooperation and internal review.
