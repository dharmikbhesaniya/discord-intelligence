# Shared intelligence architecture

## Scope and invariant

Both implementations share the conceptual intelligence engine, not access credentials or infrastructure. Authorization is a hard gate, not a ranking signal. User intent is explicit first; implicit signals only refine defaults. Source: [chat1](../chatGPT/chat1.txt), [chat2](../chatGPT/chat2.txt), [chat8](../chatGPT/chat8.txt). All diagrams are reconstructed engineering proposals, not original image exports.

## S01 — Processing cascade

```mermaid
flowchart TD
 A[Authorized event ingestion] --> B[Normalize and deduplicate]
 B --> C[Cheap rules and features]
 C --> D[Shared event understanding]
 D --> E[Candidate generation]
 E --> F[Permission and preference gate]
 F --> G[Light ranking]
 G --> H{Needs deeper inference?}
 H -->|Yes| I[Structured model signals]
 H -->|No| J[Decision engine]
 I --> J
 J --> K[Final authorization and delivery policy]
 K --> L[Inbox or digest or eligible push]
 L --> M[Feedback and calibration]
```


## S02 — Event lifecycle and continuous rescoring

```mermaid
stateDiagram-v2
 [*] --> Observed
 Observed --> Classified
 Classified --> Monitoring
 Monitoring --> Emerging
 Emerging --> Significant
 Significant --> Critical
 Significant --> Cooling
 Critical --> Cooling
 Cooling --> Emerging: new evidence
 Cooling --> Archived
 Monitoring --> Archived: expiry
 Observed --> Invalidated: deletion
 Classified --> Invalidated: deletion
 Monitoring --> Invalidated: deletion
 Emerging --> Invalidated: deletion
 Significant --> Invalidated: deletion
 Critical --> Invalidated: deletion
 Cooling --> Invalidated: deletion
 Archived --> Invalidated: deletion
 Archived --> [*]
 Invalidated --> [*]
```
Permission revocation is recipient-specific and invalidates derived items even while the shared event remains valid. Edits advance event revision; deadline changes trigger rescoring. Model confidence alone cannot establish urgency. The bot POC uses a simplified 4-state cluster lifecycle: Observed/Classified ≈ OPEN, Emerging/Significant/Critical ≈ ESCALATED, Cooling ≈ RESOLVED, Archived/Invalidated ≈ CLOSED.

## S03 — Algorithm routing and exceptional events

```mermaid
flowchart LR
 A[Event features] --> B[Semantic significance]
 A --> C[Behavioral anomaly]
 A --> D[Historical baseline]
 B --> E[Exceptional Event Engine]
 C --> E
 D --> E
 E --> F[Lifecycle and urgency]
 F --> G[Permission scoped retrieval]
 G --> H[Light ranking]
 H --> I[Heavy ranking for uncertain candidates]
 I --> J[Deduplication and fatigue]
 J --> K[Final policy]
 K --> L[Feedback]
 L --> D
```
The [algorithm catalogue](algorithm-catalogue.md) is a research backlog. X-inspired methods must be adapted to need-to-know utility, not engagement maximization; exact X production internals and parameters require source verification.

## S04 — Personal attention profile

```mermaid
flowchart TD
 A[Explicit topics and rules] --> P[Personal attention profile]
 B[Scope and mute settings] --> P
 C[Feedback: useful or irrelevant] --> P
 D[Permitted behavioral signals] --> P
 P --> E[Candidate retrieval]
 P --> F[Personalized ranking]
 P --> G[Delivery policy]
 G --> H[Quiet hours and fatigue budget]
 H --> I[Inbox digest or push]
```
**Track scope:** behavioral signals and learned profile updates apply to the native track only. The external bot uses explicit settings and user-accepted suggestions, per the [policy gate](../library/references.md#blocking-policy-gate--external-bot). Separate server policy from personal rules. Predefined rules include meetings, hackathons, deadlines, announcements, tasks and decisions. Explicit exclusions override inferred interest. The same message can have a different outcome for each eligible user.

## S05 — Logical data relationships

```mermaid
erDiagram
 USER ||--|| ATTENTION_PROFILE : configures
 USER ||--o{ USER_RULE : owns
 GUILD ||--o{ CHANNEL : contains
 CHANNEL ||--o{ SOURCE_EVENT : emits
 SOURCE_EVENT ||--o{ EVENT_REVISION : versions
 SOURCE_EVENT ||--o{ DECISION : evaluated_for
 USER ||--o{ DECISION : receives
 DECISION ||--o{ DELIVERY : schedules
 DELIVERY ||--o{ FEEDBACK : collects
```
This is a conceptual schema, not a mandate for a particular database. Store source IDs, revision, policy version, model version, reason codes and expiry. Authorization remains externally authoritative; a decision record does not confer access.

## S06 — Decision and delivery policy

```mermaid
flowchart TD
 A[Candidate and features] --> B{Authorized and opted in?}
 B -->|No| X[Discard or invalidate]
 B -->|Yes| C[Rule and structured model evidence]
 C --> D[Score utility urgency relevance miss cost]
 D --> E{Threshold and policy}
 E -->|Low| F[Suppress]
 E -->|Medium| G[Inbox or digest]
 E -->|High| H[Check quiet hours and fatigue]
 H --> I[Recheck authorization]
 I -->|Allowed| J[Deliver]
 I -->|Denied or unknown| X
```
Illustrative scoring dimensions: relevance, urgency, actionability, novelty, miss cost, confidence and fatigue. Exact formula, thresholds and weights are unvalidated; the starting values (`policy_version = 1`) are in the [plan scoring spec](../plan/README.md#4-canonical-scoring-spec-policy_version--1). Treat uncertainty, contradictory evidence and model failures as reasons to defer rather than invent a decision.

## S07 — Learning and validation

```mermaid
flowchart LR
 A[Permission-safe exposures] --> B[Explicit feedback]
 B --> C[Evaluation dataset]
 C --> D[Offline calibration]
 D --> E[Shadow evaluation]
 E --> F[Controlled inbox experiment]
 F --> G[Versioned rollout]
 G --> A
```
Evaluate precision, recall of actionable events, calibration, missed-event rate, notification fatigue, delivery latency and authorization violations. Never experiment with permissions or deliberately hide critical alerts to collect labels.
