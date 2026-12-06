# Discord Intelligence

An authorization-aware, personalized need-to-know intelligence layer for Discord. The goal is to surface important information across channels a user may access without requiring manual monitoring of every conversation.

## Two independent implementation tracks

| Track | Scope | Status |
|---|---|---|
| [External Discord bot](docs/architecture/external-bot.md) | Installable application; individual opt-in, Java 21 / Spring Boot / JDA proof of concept | Design only; bot directory is a placeholder |
| [Native Discord Intelligence](docs/architecture/native-discord.md) | Proposed first-party feature integrated with Discord's internal event, access and session services | Technical proposal, not an official Discord product |
| [Shared intelligence](docs/architecture/shared-intelligence.md) | Rules, candidate generation, ranking, event lifecycle, notification policy and feedback | Design |
| [Algorithm catalogue](docs/architecture/algorithm-catalogue.md) | Original 100 proposed algorithm candidates | Research backlog |

## Documentation

- [Phoenix-aligned native performance architecture](docs/architecture/phoenix-native-performance.md) — Rust client/server boundaries, resource budgets and benchmark strategy.
- [External bot MVP delivery plan](docs/architecture/bot-mvp-delivery.md) — independent proof of concept, Java baseline and Rust challenger, acceptance tests and submission artifacts.

- [Research and reference library](docs/library/references.md) — source-indexed engineering research, X algorithm study plan, policy gates, report traceability and experiment backlog.

- [Original master report index](docs/report/master-index.md) — 44 parts, 196 chapters, 46 appendices; planning scope 700+ pages.
- [Research archive audit and diagram crosswalk](docs/review/conversation-crosswalk.md) — eight exports, duplicate evidence and nine distinct original SVG assets.
- [Full chat archive review](docs/review/full-chat-review.md) — deduplicated turn-by-turn review, branch map, bot vs native separation, contradictions and unverified claims.
- [Technical plan](docs/plan/README.md) — locked decisions, scoring spec, [bot blueprint](docs/plan/bot-technical-blueprint.md), [native blueprint](docs/plan/native-technical-blueprint.md) and [review findings](docs/plan/review-findings.md).
- [Original conversation archive](docs/chatGPT/) — retained verbatim as source evidence.
- [Bot source directory](bot/) — reserved for implementation.

The architecture files include 26 reconstructed Mermaid diagrams. Original SVGs are retained separately. Read shared design first, then the appropriate implementation track. Model outputs and cached access information never override authoritative permissions. Native integration and provider capabilities are proposed, not independently verified facts.

## Working status

No bot implementation, deployment, full technical report, or measured production validation exists yet. Before publishing a proposal externally, verify public research citations and remove sensitive personal information from archival exports if necessary.
