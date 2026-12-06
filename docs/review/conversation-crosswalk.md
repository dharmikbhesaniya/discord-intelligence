# Research archive audit and duplicate crosswalk

Audit date: 2026-11-26. Base commit: ae12fc63705ab207e1b71a7d1906169e6ab94874.

All eight text exports were retrieved; the raw archives are preserved. Exact trimmed non-empty lines longer than 45 characters were compared as sets (not semantic deduplication or full transcript equivalence). All file paths below are relative to this directory.

| Export | Main subject | Canonical destination |
|---|---|---|
| [chat1](../chatGPT/chat1.txt) | Broad concept, X research, exceptional events, algorithm library | [shared](../architecture/shared-intelligence.md), [algorithms](../architecture/algorithm-catalogue.md) |
| [chat2](../chatGPT/chat2.txt) | Initial concept and scale | [shared](../architecture/shared-intelligence.md) |
| [chat3](../chatGPT/chat3.txt) | Native system and realtime | [native](../architecture/native-discord.md) |
| [chat4](../chatGPT/chat4.txt) | External bot and sharding | [bot](../architecture/external-bot.md) |
| [chat5](../chatGPT/chat5.txt) | Native integration and LLD | [native](../architecture/native-discord.md) |
| [chat6](../chatGPT/chat6.txt) | Market and roadmap | [report index](../report/master-index.md) |
| [chat7](../chatGPT/chat7.txt) | Complete 700+ page report plan | [report index](../report/master-index.md) |
| [chat8](../chatGPT/chat8.txt) | Jev and personalized bot implementation | [bot](../architecture/external-bot.md) |

## Overlap evidence

| Pair | Identical distinct long lines | Share of smaller set (rounded) |
|---|---:|---:|
| 1 and 2 | 179 | 100% |
| 1 and 3 | 405 | 100% |
| 1 and 4 | 267 | 88% |
| 1 and 5 | 470 | 100% |
| 2 and 4 | 179 | 100% |
| 3 and 5 | 388 | 96% |
| 4 and 5 | 222 | 73% |

These measurements are evidence of branching and substantial repeated prose, not proof that the smaller file contains no unique short lines, tables or diagrams. Never delete archival text solely on this metric. Read canonical documents for engineering decisions; consult raw files for detail and provenance. Follow-up: the [full chat review](full-chat-review.md) (§1, §7) shows chat2, chat3 and chat5 have no long lines absent from chat1 or chat4, and that chat1:1290–4917 is mostly external-plane design even where later recaps describe it as native.

## Existing SVG inventory

The original 11 SVG files contain nine distinct Git blobs. Files download (1), (2), and (3) share SHA a4188d8c7960b2bd7d8f5fe0a5fe6142444ae2ce. Preserve originals as evidence; use one canonical link for identical copies.

| Canonical original asset | Subject |
|---|---|
| [download (1)](../chatGPT/chat1-img/download%20%281%29.svg) | Immediate, emerging and temporary importance over time |
| [download (4)](../chatGPT/chat1-img/download%20%284%29.svg) | User, project, topic and community graph |
| [download (5)](../chatGPT/chat1-img/download%20%285%29.svg) | Native exceptional-event cascade |
| [download (6)](../chatGPT/chat1-img/download%20%286%29.svg) | Semantic and behavioral significance fusion |
| [download (7)](../chatGPT/chat1-img/download%20%287%29.svg) | Audience expansion and learning feedback |
| [download (8)](../chatGPT/chat1-img/download%20%288%29.svg) | Community relationships |
| [download (9)](../chatGPT/chat1-img/download%20%289%29.svg) | Latent interests and creator affinity |
| [download (10)](../chatGPT/chat1-img/download%20%2810%29.svg) | Illustrative X notification ranking funnel; values not verified |
| [download](../chatGPT/chat1-img/download.svg) | A01–J10 proposed algorithm platform |

## Open verification items

- Historical diagrams not present in the export are reconstructed, not recovered pixel-for-pixel. Existing SVG labels were inspected; no browser rendering verification performed.
- Public Discord engineering sources, current developer policies, X repository claims, Jev integration and market figures need independent verification before external publication. Do not treat archived assistant research as verified evidence.
- This repository is public and raw exports may contain personal context; review for sensitive data before further sharing. No raw archive was edited or removed in this change.
- Canonical documents are working designs and an outline, not finished LLD, a production system or a completed report.
