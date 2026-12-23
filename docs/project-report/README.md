# Project report: Attention Bot for Discord

**What this is:** the full written account of the project: what we are building and why, everything it can do, how it works, how well it works (measured), its pros, cons and risks, and every update made to the application. It is meant for reviewers, stakeholders and new team members, and is the source for any presentation or submission.

**Status (2026-12-22):** the external bot is implemented and has recorded live Discord testing. The latest reported full suite (2026-12-17) is 347 tests, zero failures and one skipped; not all manual scenarios have been executed. The native Discord feature exists as a design only. Chapters 10–11 are forward-looking application-development and QA plans, not implementation or test results.

## Chapters

| # | Chapter | Read it for |
|---|---|---|
| 1 | [Overview](01-overview.md) | the problem, the idea, the two tracks (bot and native), scope |
| 2 | [Capabilities](02-capabilities.md) | every feature: what it does, when it's used, steps, output |
| 3 | [Use cases and scenarios](03-use-cases-and-scenarios.md) | end-to-end stories with steps and results |
| 4 | [How it works](04-how-it-works.md) | architecture, pipeline, scoring, data, technology |
| 5 | [Quality and results](05-quality-and-results.md) | tests, accuracy, performance, live results |
| 6 | [Pros, cons and risks](06-pros-cons-risks.md) | strengths, weaknesses, limits, open risks, bot vs native |
| 7 | [Change log](07-change-log.md) | every application update, milestone by milestone |
| 8 | [Operations and testing](08-operations-and-testing.md) | how to run, configure, monitor and test it |
| 9 | [Work log](09-work-log.md) | every work session: request, situation, steps, output, verification |
| 10 | [Product development and capability improvement roadmap](10-capability-improvement-roadmap.md) | 31 prioritized application-level improvement items and acceptance criteria; infrastructure excluded |
| 11 | [Manual functional testing](11-manual-functional-testing.md) | 463 test specifications spanning current, regression and future cases; multi-user/three-guild setup and evidence register |

## How this report is kept up to date

A standing rule in the repository's [CLAUDE.md](../../CLAUDE.md) requires the AI assistant to add a work-log entry and update the affected chapters **every time it changes anything**: code, configuration, tests, docs or a live run. Numbers must come from the session's actual runs.

## Detailed sources

This report summarises and links to the engineering documents; it doesn't replace them:
- Plan and design: [plan README](../plan/README.md), [bot technical blueprint](../plan/bot-technical-blueprint.md), [native technical blueprint](../plan/native-technical-blueprint.md)
- Plan versus code: [implementation audit](../plan/implementation-audit.md), [review findings P1–P69](../plan/review-findings.md)
- Engineering: [bot README](../../bot/README.md), [benchmark report](../../bot/docs/benchmark-report.md), [security review](../../bot/docs/security-review.md)
- Testing: [live testing](../../bot/docs/live-testing.md), [live test scenarios (246 cases)](../../bot/docs/live-test-scenarios.md), [demo script](../../bot/docs/demo-script.md)
- Background research: [chat review](../review/full-chat-review.md), [original report outline](../report/master-index.md)
