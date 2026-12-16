# Project instructions

## Report every change (mandatory)

Every time you (the AI assistant) change anything in this repository, you must also record it in the project report in [docs/project-report/](docs/project-report/). This covers code, configuration, tests, docs, a live run or a fix. The report is how the team explains what was built, what it can do, and its trade-offs, so nothing may go unrecorded.

Before you finish a task that changed something:

1. **Add a work-log entry.** Append it to [docs/project-report/09-work-log.md](docs/project-report/09-work-log.md) using the template at the top of that file, newest at the bottom. Fill in every field:
   - **Date**, and the **request** in the user's words (paraphrased if long)
   - **Situation**: what was true before, what problem or need
   - **Use case**: who benefits and how
   - **Steps taken**: what you changed, file by file or area by area
   - **Output**: what now exists or happens differently, with concrete examples (commands, messages, results)
   - **Scenarios covered**: the cases that now behave correctly, including edge and failure cases
   - **Verification**: tests run with their counts, live checks, numbers measured; say plainly if something was not verified
   - **Pros / cons / limits** of the change
   - **Status**: committed (with the commit hash) or not, and anything left open
2. **Update the affected report chapter(s)** in the same folder:
   - a new or changed feature → [02-capabilities.md](docs/project-report/02-capabilities.md) and, if it adds a user story, [03-use-cases-and-scenarios.md](docs/project-report/03-use-cases-and-scenarios.md)
   - design or data changes → [04-how-it-works.md](docs/project-report/04-how-it-works.md)
   - new test or benchmark numbers → [05-quality-and-results.md](docs/project-report/05-quality-and-results.md)
   - new trade-offs, risks or limits → [06-pros-cons-risks.md](docs/project-report/06-pros-cons-risks.md)
   - every change → one line in [07-change-log.md](docs/project-report/07-change-log.md)
   - run or configuration changes → [08-operations-and-testing.md](docs/project-report/08-operations-and-testing.md)
3. **Keep numbers true.** Copy numbers (test counts, latencies, accuracy) from the actual run in this session, never from memory. If a number wasn't re-measured, keep the old one and give its date.
4. **Keep detailed docs in step.** If the change affects the plan or engineering docs, update them too: [docs/plan/](docs/plan/) (audit, review findings with a new `P<n>` entry, blueprint) and [bot/docs/](bot/docs/) (security review, benchmark report, live-test scenarios).

Questions or explanations that change nothing need no entry.

## Other project rules

- Never commit secrets: `bot/.env` (Discord token, content key) and `bot/tools/live-feed.local.json` are git-ignored; keep it that way.
- Use Java 21: `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`. Tests need Docker running (PostgreSQL via Testcontainers).
- Before saying something works: run `./mvnw test` in `bot/` and `python3 bot/tools/check_contracts.py`, and report the counts.
- Commit or push only when the user asks.
