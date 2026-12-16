# 6. Pros, cons and risks

## 6.1 Pros (strengths)

| Strength | Why it matters |
|---|---|
| **Permission-exact** | Uses Discord's own permission calculation (category, channel, role, member, Administrator, private threads), checked three times. Zero leaks on the test corpus |
| **Opt-in and explicit** | Nothing happens for members who didn't opt in; every choice is the member's own; nothing is inferred |
| **Explainable** | Every decision is stored with its reasons; **Why?** explains it in plain words |
| **Quiet** | About 4.5 % of messages are worth a push; push precision is 0.902, against 0.515 for a keyword bot |
| **Fast** | Decisions in ~5 ms; DMs about 1–3 s after posting, live |
| **Flexible criteria** | Topics (built-in and server-defined), keywords, channels, kinds of message, own message kinds (name + words), own rules (words + topics + kinds + channels), *Alert me like this*, *Describe in words* |
| **Respects people's time** | Quiet hours, hourly limit, delivery modes, digest, no double pings, one DM per 5 s with combined updates |
| **Privacy by design** | Encrypted, short-lived text; deleted on delete; `/attention forget`; logs without content; redacted text for the optional AI |
| **Works without AI** | Rules decide; the AI is optional, admin-approved, time-limited and fail-safe |
| **Robust** | Transactional outbox, retries, dead letter, catch-up after downtime, automatic restart, alerting |
| **Cheap to run** | One small process (heap ~64 MiB under 100 messages/s) plus PostgreSQL; no paid services required |
| **Understands context** | Negation, past events, plans, jokes and instruction-like text are not mistaken for emergencies. Replies and threads stay with their incident, so a fix in the thread resolves it. Cross-posts are one event. Several people confirming a suspected problem turns it into an alert |
| **Well tested** | 273 automated tests on a real database; contract cross-checked in two languages; 103-case manual plan |

## 6.2 Cons (weaknesses)

| Weakness | Effect | Mitigation |
|---|---|---|
| **Members must opt in** | Value only for people who set it up | Short setup; *Alert me like this* to learn by example |
| **DMs only** | Notifications arrive as DMs, not as native Discord notifications | Native track (B) would fix this; digest reduces DM volume |
| **Rule-based language understanding** | Understands words and patterns, not meaning. Held-out urgency is 33/40; new tricky phrasings are right about 79 % of the time (fresh holdout2 11/14) | Optional AI model; members' feedback; own rules; re-tune on real messages from the server |
| **Crowd confirmation needs replies or threads** | People who confirm with a plain message in the channel (not a reply) aren't counted | Encourage replies or threads for incidents; the suspected incident is still in the inbox |
| **Cross-posts merge identical text** | Two genuinely separate events with identical wording (6+ words) within an hour count as one | Rare in practice; the second one is in the inbox |
| **"Describe in words" is a keyword parser** | Long or subtle sentences may produce a rough draft | The draft is always shown for editing; quotes give exact phrases |
| **A topic, channel or followed kind alone doesn't interrupt** | Calm matching messages go to the inbox or digest, which can surprise users | By design (quiet); always keywords and *notify* rules force a DM; explained in **Why?** |
| **Same incident within 15 minutes is merged** | A second, different problem in the same channel shortly after may not DM again | Escalation still re-notifies; inbox shows it |
| **Synthetic tuning data** | Real-world accuracy unknown | Re-measure on a real server; feedback loop |
| **Privileged intents** | Above 10,000 users the app needs Discord's review (renewed yearly) | Limited mode works without Message Content |
| **One process** | In-memory rate limits and caches; no horizontal scaling | Move limits to Redis if scaled out |
| **Candidate cap 200** | In huge servers, members beyond 200 for one message get it in the inbox | Product decision pending (P48) |
| **At-least-once delivery** | A crash mid-send can repeat one DM | Accepted (rare) |

## 6.3 Limits by design

- **No access means no alert.** The only exception is admin-approved sharing, which sends a summary without text or link.
- **The bot can't post in channels;** it only DMs.
- Regex rules and "follow a person" rules are not offered; person rules wait for Discord's policy answer.
- Edits and deletes made while the bot was offline can't be recovered, because Discord doesn't replay them.
- Members' own rules never bypass permissions.

## 6.4 Risks and open items

| # | Risk / open item | Status |
|---|---|---|
| R1 | Duplicate DM after a crash mid-send | Accepted |
| R2 | Long database outage: messages wait in memory; beyond ~30 s some could be lost | Accepted for now; follow-up: bounded retry buffer |
| R3 | Candidate cap 200 | Product decision pending |
| R4 | Single process assumption | Accepted for V1 |
| R5 | Health and metrics endpoints have no authentication | Moved to management port 8081 (localhost only in Compose); never expose it. Port 8080 is the public web dashboard |
| R6 | Discord policy questions (content use, AI vendor, person rules) | Open: [policy checklist](../../bot/docs/policy-checklist.md) |
| R7 | AI vendor data retention terms (zero retention is enterprise-only) | Open |
| R8 | Live permission behaviour on real servers | In progress: [103 scenarios](../../bot/docs/live-test-scenarios.md) |
| R9 | Alert sharing reveals that something urgent happened in a hidden channel (and its kind, topics, channel name) | By design, only when an admin turns it on; audited |
| R10 | The test bot token was posted in chat during testing | **Reset it** in the Developer Portal |
| R11 | The live test server has real members and *read private channels* switched on | Turn private channels off unless intended |
| R12 | Web sessions can't be revoked on the server: signing out clears the cookie, but a copied cookie stays valid until it expires (7 days) | Accepted for now; follow-up: server-side session list or shorter lifetime (`WEB_SESSION_TTL_HOURS`) |
| R13 | The web dashboard is public on port 8080 | Run behind HTTPS with `WEB_SECURE_COOKIES=true`; OAuth redirect URL must match exactly; health and metrics are on private port 8081 |
| R14 | A bot instance ran on 2026-12-14–16 with dev sign-in on, connected to the live server and listening on all network interfaces | **Closed 2026-12-16:** the process was stopped; the code now refuses this combination at startup; `bot/.env` has `WEB_DEV_LOGIN_ENABLED=false` |

## 6.5 Bot versus native

| | External bot (built) | Native feature (designed) |
|---|---|---|
| Delivery | DM | Native notification, badges, in-client highlights |
| Knows what you've read | No | Yes |
| Setup | Admin installs, members opt in | Could be a user setting |
| Data | The bot stores encrypted text briefly | Stays inside Discord |
| Availability | Now, any server | Only if Discord builds it |
| Control | Full (our code) | Discord's roadmap |

## 6.6 Recommendation

The external bot is ready for a **pilot on a server with consenting members**. Before that:
- reset the token;
- finish the policy checklist;
- run the 103 live scenarios;
- re-measure accuracy on real messages.
