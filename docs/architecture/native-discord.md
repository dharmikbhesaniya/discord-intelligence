# Native Discord Intelligence — first-party proposal

> Extension: [Phoenix-aligned performance architecture](phoenix-native-performance.md) adds the proposed shared Rust client feature, integration contract and performance budgets. It does not assume access to Discord's internal source code.

## N01 — System context and asynchronous integration

This is a hypothetical Discord-owned service, not a claim about undisclosed production internals. Sources: [chat3](../chatGPT/chat3.txt), [chat5](../chatGPT/chat5.txt), [chat1](../chatGPT/chat1.txt). The native feature requires no third-party server bot installation, but still obeys native permissions, privacy controls and product opt-in.

```mermaid
flowchart TD
 U[Discord Client] --> API[Existing API and message service]
 API --> DB[(Existing message storage)]
 DB --> F[Existing message fanout]
 F --> G[Existing session gateway]
 DB -. committed event contract .-> E[Proposed async integration]
 E --> Q[Durable intelligence stream]
 Q --> C[Shared event understanding]
 C --> P[Permission scoped candidates]
 P --> R[Personalized ranking]
 R --> N[Final authorization and policy]
 N --> I[Native inbox]
 N --> G
 G --> U
```
Use a committed-event interface, CDC or outbox-equivalent suited to actual internal storage. Never require synchronous AI calls on message creation. Existing chat should remain available during intelligence outages.

## N02 — Horizontal gateway and session routing

```mermaid
flowchart LR
 A[Client A] <--> G1[Gateway node 1]
 B[Client B] <--> G2[Gateway node 2]
 C[Client C] <--> G3[Gateway node 3]
 M[Message service instance] --> R[Existing relay or fanout plane]
 R --> G1
 R --> G2
 R --> G3
 I[Intelligence notification worker] --> P[Recipient routing]
 P --> S[Session registry or relay]
 S --> G1
 S --> G2
 S --> G3
 P --> O[(Durable inbox)]
```
A user may have multiple sessions across nodes. Route to active sessions by user identity and session mapping, not by assuming the message writer and recipient use the same gateway. This is a proposed logical contract, not a verified internal topology.

## N03 — Candidate resolution without all-user fanout

```mermaid
flowchart TD
 A[Committed message event] --> B[Context and shared feature extraction]
 B --> C[Relevant topic and rule index]
 B --> D[Graph and relationship index]
 B --> E[Exceptional event audience expansion]
 C --> F[Union and dedup candidates]
 D --> F
 E --> F
 F --> G[Intersect authoritative visibility]
 G --> H[Opt-in and scope policies]
 H --> I[Bounded lightweight ranking]
 I --> J[Selected deeper ranking]
 J --> K[Recipient decisions]
```
Resolve relevant cohorts and intersect with authorized audience before per-user processing. Large guilds require bounded candidate generation and explicit backpressure. Candidate indexes are optimizations, not authorization sources.

## N04 — Message, edit and deletion order

```mermaid
sequenceDiagram
 participant M as Existing Message Service
 participant E as Committed Event Interface
 participant Q as Intelligence Stream
 participant W as Intelligence Worker
 participant I as Derived Store
 M->>E: Commit message revision
 E->>Q: Publish source event
 Q->>W: At least once delivery
 W->>I: Upsert newer revision only
 M->>E: Commit edit or deletion
 E->>Q: Publish newer revision
 Q->>W: Process revision
 W->>I: Rescore or tombstone
 Note over W,I: Ignore stale replay and cancel outdated deliveries
```
Per-source ordering, revision fencing, deduplication and reconciliation are required. Do not assume a global event order.

## N05 — Authorization and revocation

```mermaid
sequenceDiagram
 participant A as Authoritative Discord Access Service
 participant C as Candidate Engine
 participant D as Delivery Service
 participant I as Native Inbox
 C->>A: Resolve authorized recipients
 A-->>C: Authorized scope and version
 C->>D: Recipient decision with source revision
 D->>A: Check current access
 alt Allowed
 D->>I: Persist authorized reference
 else Denied or unknown
 D->>D: Suppress
 end
 A->>I: Permission invalidation event
 I->>I: Remove or hide affected references
 Note over A,I: Recheck again when opening item
```
Apply guild role overrides, channel restrictions, thread membership, source deletion and opt-in changes. Authorization must fail closed; avoid unauthorized summaries, embeddings and cross-channel context leakage.

## N06 — Reliability, backpressure and degraded mode

```mermaid
flowchart TD
 A[Committed event stream] --> B[Priority and lag monitoring]
 B --> C{Capacity available?}
 C -->|Yes| D[Normal cascade]
 C -->|No| E[Bounded queues and coalescing]
 E --> F[Defer low priority inference]
 F --> G[Rules only or inbox fallback]
 D --> H[Versioned decisions]
 G --> H
 H --> I[Authorization and delivery]
 B --> J[Dead letter and reconciliation]
 J --> B
```
Protect message availability and authorization ahead of intelligence freshness. Measure queue lag, end-to-end latency, dropped/coalesced events, cost per processed event, and permission failures. Actual scale and SLO targets require measured workloads.

## N07 — Data and service ownership

```mermaid
flowchart TD
 M[(Existing message store)] --> E[Event reference and revision]
 E --> F[Scoped feature store]
 U[(Native identity and permissions)] --> P[Authorization interface]
 P --> C[Candidate service]
 F --> C
 R[(Personal preference store)] --> C
 C --> D[Decision store]
 D --> O[Delivery outbox]
 O --> I[Native inbox and gateway]
 I --> L[Feedback store]
 L --> R
```
Existing Discord storage is not redesigned by the proposal. Derived data retention, regional isolation, encryption, deletion and access propagation need explicit contracts. Historical public engineering statements are evidence to investigate, not proof of current internal architecture.

## N08 — Production rollout

```mermaid
flowchart LR
 A[Synthetic replay] --> B[Offline labeled evaluation]
 B --> C[Shadow processing]
 C --> D[Opt in internal cohort]
 D --> E[Limited guild and user cohorts]
 E --> F[Gradual rollout]
 F --> G[Production monitoring]
 G -->|Guardrail breach| H[Disable intelligence path]
```
Go/no-go gates: no authorization leaks, acceptable critical-event recall, calibrated precision, measurable user value, bounded cost, no regression to core chat SLOs. Product and engineering leadership must approve measured thresholds.
