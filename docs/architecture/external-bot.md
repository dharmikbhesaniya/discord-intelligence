# External Discord bot — proof of concept

> Implementation sequence, resource benchmarks and submission scope: [MVP delivery plan](bot-mvp-delivery.md). Java remains the baseline pending an equivalent Rust challenger benchmark; no runtime migration has been approved.

> **Platform-policy gate (2026-11-26):** Read the [research library, especially DIS-09](../library/references.md#blocking-policy-gate--external-bot), before implementing this design. Do not use Discord API data to profile users or relationships or train AI/ML on API-derived message content without express Discord permission. Limit the bot to approved functionality and explicit preferences; behavioral and graph-learning ideas below are not approved external-bot features. Use synthetic data for experiments and verify third-party inference data handling. This note supersedes conflicting historical design suggestions.

## B01 — Product boundary and deployment

A server administrator installs a Discord application; each participant opts in and configures a personal Attention Profile. One public bot identity can have multiple gateway shard workers. No self-bots, normal-user tokens, client scraping, or cross-server access outside the installation. Source: [chat4](../chatGPT/chat4.txt) and [chat8](../chatGPT/chat8.txt).

Initial stack proposed in chat8: Java 21, Spring Boot, JDA, PostgreSQL and Redis; Jev behind an inference interface. Kafka and independent workers are later scale-out options, not MVP prerequisites. Provider availability, schema, retention and pricing require verification.

```mermaid
flowchart TD
 D[Discord Gateway and REST API] --> A[JDA adapter]
 A --> Q[Bounded durable ingestion]
 Q --> P[Spring Boot modules]
 P --> R[Rules and candidate engine]
 R --> M[Attention engine and Jev adapter]
 M --> N[Notification engine]
 P --> S[(PostgreSQL)]
 P --> C[(Redis)]
 N --> D
 N --> W[Optional personal dashboard - V2]
```


## B02 — Installation and individual enrollment

```mermaid
sequenceDiagram
 actor Admin
 actor Member
 participant Discord
 participant Bot
 participant DB
 Admin->>Discord: Install app and configure permissions
 Discord->>Bot: Guild available
 Bot->>DB: Store guild policy
 Member->>Bot: /setup or authorized interaction
 Bot->>Member: Private configuration response
 Member->>Bot: Select topics, scopes and delivery
 Bot->>DB: Save opt-in and profile
 Bot->>Member: Confirm settings
```
A guild install does not opt in every member. Support /setup, /rules, /preferences, /digest, /pause and /forget or equivalent interactions (the [bot blueprint](../plan/bot-technical-blueprint.md#43-commands-and-components) maps these to an `/attention` command group — decided 2026-12-06: `/attention` is used); a web dashboard is optional and deferred to V2. DM delivery is not guaranteed; handle blocked DMs and offer a permission-safe alternative.

## B03 — Message-to-notification sequence

```mermaid
sequenceDiagram
 participant G as Discord Gateway
 participant A as JDA Adapter
 participant Q as Durable Queue
 participant E as Event Engine
 participant P as Permission Service
 participant J as Jev Adapter
 participant N as Notification Engine
 G->>A: MESSAGE_CREATE or UPDATE
 A->>Q: Persist normalized event
 Q->>E: Consume event revision
 E->>E: Cheap rules and candidate search
 E->>P: Check bot and candidate access
 alt Authorized and opted in
 E->>J: Minimal scoped structured input
 J-->>E: Signals and confidence
 E->>N: Versioned decision
 N->>P: Recheck access before disclosure
 P-->>N: Allow or deny
 N->>G: Deliver via supported REST endpoint
 else Denied or uncertain
 E->>E: Suppress
 end
```
Use a REST delivery adapter, not the inbound Gateway connection, to send Discord messages. Message-content intent and applicable approvals, channel/thread access, membership and API rate limits govern ingestion.

## B04 — Sharding and failure isolation

```mermaid
flowchart LR
 D[Discord Gateway] --> S1[Shard worker A]
 D --> S2[Shard worker B]
 S1 --> Q[Durable event stream]
 S2 --> Q
 Q --> W1[Processing worker A]
 Q --> W2[Processing worker B]
 W1 --> O[User partitioned delivery queue]
 W2 --> O
 O --> R[REST rate limited dispatcher]
 R --> D
 Q --> L[Dead letter and replay]
```
Honor Discord's shard assignment and session start/concurrency limits. Track sequence and resume state; gateway reconnects can replay events. Partition source events by channel and delivery by recipient; idempotency keys must include revision and recipient.

## B05 — Jev and generative model boundary

```mermaid
flowchart TD
 A[Eligible candidate and scoped features] --> B[Structured inference adapter]
 B --> C[Validate output schema and confidence]
 C --> D[Deterministic policy and ranking]
 D --> E{Explanation needed?}
 E -->|No| F[Template notification]
 E -->|Yes| G[Optional generative model]
 G --> H[Validate source evidence]
 H --> F
```
Use Jev as a proposed provider for structured relevance and classification only. It must not decide authorization, execute embedded message instructions, or control delivery. Timeout and schema errors fall back to deterministic rules or deferred inbox decisions.

## B06 — Implementation sequence and module dependencies

```mermaid
flowchart TD
 A[Discord adapter and command handlers] --> B[Identity guild and profile modules]
 B --> C[Persistence and event journal]
 C --> D[Rules and candidate modules]
 D --> E[Permission and attention modules]
 E --> F[Inference adapter]
 F --> G[Notification and outbox]
 G --> H[Feedback and audit]
 H --> I[Load tests and deployment]
```
Start with a modular monolith, explicit module boundaries, bounded asynchronous workers and Postgres migrations. Test with a private test guild and synthetic content before real participants. Split services only when operational evidence warrants it.

## B07 — Permission revocation

```mermaid
sequenceDiagram
 participant D as Discord
 participant P as Permission Cache
 participant Q as Pending Delivery
 participant I as Intelligence Store
 D->>P: Role channel membership or thread change
 P->>P: Invalidate affected authorization
 P->>Q: Cancel or revalidate pending items
 P->>I: Revoke affected derived items
 Q->>P: Check current access before send
 P-->>Q: Deny if uncertain
```
Previously delivered DMs may remain visible; do not promise recall. Prefer source links and minimal previews, and remove bot-controlled cached content where possible. Avoid leaking source text in logs or untrusted model requests.
