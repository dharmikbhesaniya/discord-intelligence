# Live permission checklist (manual, private test server)

Automated tests cover our rules around access (fail closed, private threads, unknown members) and a fixture
permission matrix. Discord's own permission calculation (roles, channel overwrites, member overwrites) is done by
JDA from live server data, so it is verified here by hand with real accounts. Run it after M4 and again before the
demo. Use only test accounts and synthetic messages.

Setup: the bot is in your test server, `/admin setup` is on, and all channels below are included.
Two test members **A** and **B** opt in with `/attention setup` and both watch the topic `redis`.

| # | Situation | Post as a third account | Expected candidates (check the bot log line `candidates=` once M5 logs decisions, or a debug breakpoint in `CandidateEngine`) |
|---|---|---|---|
| 1 | `#eng` visible to role *engineer*; A has it, B doesn't | "redis is down" in #eng | A only |
| 2 | Give B the role *engineer* | same | A and B |
| 3 | Add a **member overwrite** denying View Channel to A on #eng | same | B only |
| 4 | Private channel `#leads` visible to A only (role + overwrite) | "redis" in #leads | A only |
| 5 | Public thread in #eng | "redis" in the thread | everyone who can see #eng |
| 6 | **Private thread** in #eng, A added, B not | "redis" in the thread | A only (B can see #eng but isn't in the thread) |
| 7 | B gets *Manage Threads* on #eng | same private thread | A and B |
| 8 | A runs `/attention pause` | "redis" in #eng | not A |
| 9 | Restart the bot, then post | "redis" in #eng | same as before restart (members are reloaded on startup) |
| 10 | Remove the bot's own access to #eng | "redis" in #eng | nothing stored (V-ING-05) |

Record the date, JDA version and results below. Any unexpected candidate is a release blocker.

| Date | JDA | Result | Notes |
|---|---|---|---|
| | | | |
