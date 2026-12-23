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
| **AI only where it helps, Jev in charge of judgments (P68, P69)** | With keys and the admin's OK, Jev gives a second opinion when rules are unsure, finds messages *about* what members follow even without its words, and settles close calls at the DM line; Claude or ChatGPT drafts rules from full sentences and summarizes long messages. Every answer is checked; the deterministic table still decides; daily ceilings cap spend |
| **Robust** | Transactional outbox, retries, dead letter, catch-up after downtime, automatic restart, alerting |
| **Cheap to run** | One small process (heap ~64 MiB under 100 messages/s) plus PostgreSQL; no paid services required |
| **Understands context** | Negation, past events, plans, jokes and instruction-like text are not mistaken for emergencies. Replies and threads stay with their incident, so a fix in the thread resolves it. Cross-posts are one event. Several people confirming a suspected problem turns it into an alert |
| **Well tested** | 599 automated tests on a real database; contract cross-checked in two languages; 310-case manual plan |

## 6.2 Cons (weaknesses)

| Weakness | Effect | Mitigation |
|---|---|---|
| **Members must opt in** | Value only for people who set it up | Short setup; *Alert me like this* to learn by example |
| **DMs only** | Notifications arrive as DMs, not as native Discord notifications | Native track (B) would fix this; digest reduces DM volume |
| **Rule-based language understanding** | Without AI it understands words and patterns, not meaning. Held-out urgency is 33/40; new tricky phrasings are right about 79 % of the time (fresh holdout2 11/14) | Optional Claude help (P68: second opinion, meaning match); members' feedback; own rules; re-tune on real messages from the server |
| **Crowd confirmation needs replies or threads** | People who confirm with a plain message in the channel (not a reply) aren't counted | Encourage replies or threads for incidents; the suspected incident is still in the inbox |
| **Cross-posts merge identical text** | Two genuinely separate events with identical wording (6+ words) within an hour count as one | Rare in practice; the second one is in the inbox |
| **"Describe in words" without AI is a keyword parser** | Long or subtle sentences may produce a rough draft | With AI on, Claude or ChatGPT drafts it (P68, P69); the draft is always shown for editing; quotes give exact phrases |
| **AI help is unmeasured on real traffic** | How much Jev and the writer improve accuracy is not yet measured; they can be wrong. Jev adds up to the 3 s timeout to an uncertain message, and a close-call member's DM waits for one more Jev call (others don't wait); a summary adds up to 3 s to a long-message DM | Rules stay in charge; a meaning match never DMs on its own; Jev moves a close call one step at most and never takes back an outage or mention; drafts are reviewed; budget, timeout, breaker and daily ceilings; measure with keys on the golden and challenge sets |
| **AI costs money and depends on vendors** | Jev is $0.042 per million input tokens (output free; half price until 2026-12-31); Claude Haiku 5.5 and gpt-6-luna are $0.10 / $0.50 per million input / output tokens, roughly $0.0001–0.0002 per call here; three vendors (TypeSafe, Anthropic or OpenAI) | Daily ceilings (3000 + 1000 Jev, 300 writer) cap worst-case spend at about $0.40/day (estimate); one Jev call per message for understanding; no AI for backfill; admin opt-in per server; switches per job; `ATTENTION_DECISION_MODEL=none` / `ATTENTION_WRITER_MODEL=none` turn the roles off |
| **A topic, channel or followed kind alone doesn't interrupt** | Calm matching messages go to the inbox or digest, which can surprise users | By design (quiet); always keywords and *notify* rules force a DM; explained in **Why?** |
| **Same incident within 15 minutes is merged** | A second, different problem in the same channel shortly after may not DM again | Escalation still re-notifies; inbox shows it |
| **Synthetic tuning data** | Real-world accuracy unknown | Re-measure on a real server; feedback loop |
| **Privileged intents** | Above 10,000 users the app needs Discord's review (renewed yearly) | Limited mode works without Message Content |
| **One process** | In-memory rate limits and caches; no horizontal scaling | Move limits to Redis if scaled out |
| **Fan-out ceiling 1000** | Past 1000 members for one message it's inbox only; members 201–1000 get their DM up to 4 minutes later (DEV-19) | Owner's choice (P48 closed) |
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
| R3 | Candidate cap 200 | Resolved by DEV-19 (batches of 200, ceiling 1000) |
| R4 | Single process assumption | Accepted for V1 |
| R5 | Health and metrics endpoints have no authentication | Moved to management port 8081 (localhost only in Compose); never expose it. Port 8080 is the public web dashboard |
| R6 | Discord policy questions (content use, AI vendor, person rules) | Open: [policy checklist](../../bot/docs/policy-checklist.md) |
| R7 | AI vendors' data terms (TypeSafe, Anthropic and OpenAI: data use, retention; TypeSafe says Jev isn't trained on customer data, zero retention is enterprise-only) | Open; the admin notice tells admins to check them before enabling AI for private channels |
| R8 | Live permission behaviour on real servers | In progress: [310 scenarios](../../bot/docs/live-test-scenarios.md) |
| R9 | Alert sharing reveals that something urgent happened in a hidden channel (and its kind, topics, channel name) | By design, only when an admin turns it on; audited |
| R10 | The test bot token was posted in chat during testing | **Still open — checked 2026-12-22 (DEV-07): the token in `bot/.env` is still the exposed one.** Reset it in the Developer Portal (Bot → Reset Token) and update `bot/.env` |
| R11 | The live test server has real members and *read private channels* switched on | Turn private channels off unless intended |
| R12 | ~~Web sessions can't be revoked on the server~~ | **Fixed 2026-12-22 (DEV-05):** sessions are stored on the server by a hash of a random cookie token; sign-out and expiry end them for every copy of the cookie |
| R13 | The web dashboard is public on port 8080 | Run behind HTTPS with `WEB_SECURE_COOKIES=true`; OAuth redirect URL must match exactly; health and metrics are on private port 8081 |
| R15 | The Anthropic SDK (P68) added 18 runtime libraries that haven't been vulnerability-scanned yet | Open: run the OSV scan before the next release |
| R16 | AI answers are probabilistic: a wrong meaning match, close call or summary | Meaning matches only reach the inbox/digest and say *matched by Jev*; a close call moves one step at most, says *Jev judged…*, and is never applied against an outage, a mention, quiet hours, caps or delivery mode; summaries are labelled AI and shown above the original text; drafts are reviewed |
| R18 | Close-call edges (P69 review) | **Fixed (DEV-16, 2026-12-23):** Jev is asked on separate workers, not the message lane; a held item stays out of the digest while judged and a late answer can't add a DM to a digested item; an unsettled item falls back to the rules' outcome after 2 minutes; critical alerts are never held. ("@name" in labels: fixed in DEV-06.) |
| R17 | Daily AI ceilings are counted in memory: a restart starts the day's count again, and one busy server can use a day's shared ceiling | Accepted: restarts are rare and the per-server per-minute budget still applies; the ceiling is the operator's spending limit working as intended (P69) |
| R19 | One refused DM (the member's DM privacy setting) used to silence the member in that server for good: nothing cleared *DMs unavailable* (bug P70) | **Fixed 2026-12-17:** `/attention resume`, `/attention setup` and the web's **I turned DMs back on** clear it; test `refusedDmsComeBackAfterResumeOrSetup_P70`; live cases U-75, U-76, W-21 |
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
- run the 310 live scenarios (including the AI cases A-01…A-29 if AI will be used);
- re-measure accuracy on real messages.


## 6.7 Capability improvement follow-up (2026-12-22)

[Chapter 10](10-capability-improvement-roadmap.md) defines 31 prioritized application-only improvement items. Static-review risks (authorization timing, private-thread source scope, contextual resolution, digest and AI handling) require reproduction and regression tests before being described as confirmed or resolved. Infrastructure/deployment is deliberately excluded from this phase.

## DEV-01 remaining limitations
The additional checks narrow, but cannot eliminate, the race between the last observed Discord permission and external DM acceptance. JDA observes gateway state, not an atomic authorization/send transaction. Remaining work includes current non-Quiet modes/quiet hours and personal-rule changes, bot visibility and stale gateway handling, digest incident resolution, concurrency boundaries, richer race tests, and full regression/live verification. Do not treat the change as a completed privacy guarantee. Also: when the bot can't look up a source (e.g. an archived thread missing from Discord's cache), it is treated as private, so with *Skip private channels* on such a DM is cancelled (safe side; expected to be rare). Delivery counters can count one cancellation twice when two checks race (metrics only).

## DEV-02 remaining limitations
The mapper change corrects the identified parent-only classification in code. Live source behavior, private-thread membership/invite/removal, category overwrites, archived threads, forum and permissions interactions remain to be tested. No claim of complete coverage of every Discord source type.

## DEV-03 remaining limitations
Context is now limited to one place, but the incident itself is still shared across a cross-post: a "fixed" message in the private copy resolves it, so a pending DM about the public copy is cancelled (`RESOLVED_BEFORE_SEND`), and "down again" there reopens it. Nothing private is shown, but a private message can change what a public reader is sent. Splitting resolution by place belongs with DEV-08/DEV-09. Public threads not started from a message are treated as their own place (less context, never more).

## DEV-04 remaining limitations
A shared alert still reveals, by design (P64), that an urgent message of a given kind was posted in a named channel, and which of the member's topics it matched. That is the agreed minimum; an admin who finds even the topic too much should not share that channel. A DM already delivered can't be recalled after sharing is removed. In threads the bot can't look up (e.g. archived), nothing is shared.

## DEV-05 remaining limitations
There is no "sign out everywhere" button yet (each browser signs out on its own; an operator can delete a user's rows from `web_session`). The server list shown on the dashboard is the one Discord reported at sign-in; access itself is always checked live. Deploying this change signs everyone out once.

## DEV-06 remaining limitations
Redaction is pattern-based: it removes the common shapes of identities and secrets, not every possible one (an unusual token format or a name typed without "@" still goes through). If an admin shortens the text retention, summaries already cached keep their earlier expiry (at most the old retention). The vendors' data terms (R7) still need the owner's review before AI is used on real servers.

## DEV-07 status
No secret-handling bug was found (git history, settings objects, logs, startup failures, exposed endpoints). DEV-07 can't be closed by code: it waits on the owner to reset the bot token (R10), review the AI vendors' data terms (R7) and record consenting test accounts and servers (policy checklist §B).

## DEV-08 remaining limitations
Resolution is judged by English word rules, so other languages, sarcasm ("great, fixed again…") and unusual phrasing can still be misread; it errs towards keeping an incident open (alerts still go out) rather than closing it. Which incident a message resolves is still decided by reply, thread or same-channel grouping, and a cross-posted incident still shares one resolved state (DEV-09).

## DEV-09 remaining limitations
Incidents are told apart by words, so two reports about the same outage that share no specific name ("Redis down" then "checkout broken") become two incidents (two DMs), and two different outages that share a name ("checkout") still merge. Unknown generic words can also cause a match. Cluster states remain OPEN/ESCALATED/RESOLVED. A cross-posted incident still shares one state across channels (one DM per event; a fix in one copy resolves both). Open finding P71: "still down" follow-ups are classified OTHER, so they neither join nor alert.

## DEV-10 remaining limitations
Facts come from English patterns: other wording ("let's do Friday instead", "sync shifted an hour"), other languages and unusual date formats are missed, and a pattern can occasionally pick the wrong time when a message names several. Owners are taken only from explicit wording ("X owns", "owner:", "assigned to"), not from mentions. Facts aren't stored or used for reminders, and the digest doesn't show them yet. R-LANG-07 (two outages named in one message) relies on DEV-09's incident names; no separate fact for it.

## DEV-11 remaining limitations
Ready-made kinds match by their words (and by meaning when Jev is on), so wording outside the list is missed and a common word ("grant", "competition", "spam") can match unrelated messages for the members who chose that kind. They are not new built-in kinds: the classifier still labels such messages OTHER/ANNOUNCEMENT, and urgency still comes from the message. Each counts towards a member's 10 own kinds.

## DEV-12 remaining limitations
Hindi and Gujarati support is a short list of romanised phrases written by the developer, not a native speaker; native scripts (Devanagari, Gujarati script) aren't covered, and a native reviewer should check and extend the list (R-LANG-21). Typos are a fixed list, not fuzzy matching. A message that mixes a real report with a code block is judged on its own words only. The corpus push-precision figure depends on the time of day the test runs. P72 (a compile error hidden by IDE builds) showed that `./mvnw test` alone can pass on code that doesn't compile from scratch; use `./mvnw clean test` before committing.

## DEV-13 notes
Per-kind thresholds and recalibration were not done: DEV-13 allows them only with held-out evidence of better precision/recall, and none exists yet (it would need labelled real traffic). Pinned as current policy, worth an owner's look: a critical alert with low rule confidence goes to the digest, not a DM (critical exempts quiet hours and the hourly limit, not low confidence); an always-notify rule is still deferred by the hourly limit, cooldown and caught-up messages.

## DEV-14 remaining limitations
Conflicts are found by shared parts, not by analysing which messages could really match both (e.g. "staging" and "staging & down" overlap; a rule on *#qa* and one with no channel overlap too). Warnings don't block saving, and nothing warns about two rules that merely repeat each other's effect (two *notify* rules). Negative phrases and rule priority are left for after the owner approves a spec, as DEV-14 asks.

## DEV-15 remaining limitations
Undo covers the latest applied suggestion per notification; it can't undo a suggestion applied before this change (no stored reverse). *Wrong kind or urgency* doesn't ask which kind was right; it's a count for tuning, and nothing adjusts the rules automatically (by design). The web undo path has no automated test.

## DEV-16 remaining limitations
The close-call workers live in one process: a restart while an item is held leaves it to the 2-minute digest fallback (never lost, but Jev's answer is). A held member waits up to ~3 s (Jev's timeout) for a possible DM, as before; only other messages no longer wait.

## DEV-17 remaining limitations
A replaced key takes effect after a restart (or the next 6-hourly check). The Jev check costs one tiny call per check (about a fraction of a cent a day). Accuracy, speed and cost with a working Jev (R-AI-18) can't be measured until TypeSafe accepts the key; the Claude check is covered by code review and the shared HTTP helper, not by its own test.

## DEV-18 remaining limitations
- **A bot that serves only one server gets half of each daily ceiling by default.** The share stops one server using up the day for all the others, but with one server nobody else would have used the rest. Set `ATTENTION_AI_SERVER_SHARE=1` for a single-server bot.
- Each AI call now costs two small database updates (their cost was not measured).
- Under heavy load, two calls racing for the last unit can both be refused for a moment, because a server's unit is given back only after the shared ceiling refuses. Never more calls than the ceiling, sometimes one fewer.
- The concurrency limit is per bot instance, not shared across instances.
- Old rows in `model_daily_usage` are not deleted (one row per job, server and day: small).

## DEV-19 remaining limitations
- Members 201–1000 get their DM 1–4 minutes after the first 200 (on purpose: one message never sends hundreds of DMs at once). Past 1000 members it's still inbox only.
- Batch order is by match strength, then by Discord id, so among equally strong matches the order is fixed, not rotated.
- Close calls are judged by Jev only for the first 200; later batches get the rules' outcome.
- If the same member already has another DM being sent, a waiting batch DM can ride along in that combined DM (P59), so they may get it slightly earlier. Never an extra DM.
- Not tested on real Discord: a 1000-member fan-out would DM real accounts. Discord's own limits for a bot DMing that many members are not measured.

## DEV-20 remaining limitations
- A digest shows as many of up to 15 items as fit, usually about 8–9 with links. The rest are counted and wait in the inbox; it's one DM, not several.
- Items carried in a combined DM have no buttons of their own. Their **Why?** and feedback are in the inbox (`/attention inbox`, `/attention why`).
- Handing back combined items that don't fit is covered by the composer test, not end to end: with real lengths, a main DM plus 5 items stays under 2,000.
- A message Discord refuses is not retried (the DM is dead-lettered; the digest is skipped for the day and its items stay in the inbox).

## DEV-21 remaining limitations
- Edits and deletes made while the bot was offline aren't recovered (the restart catch-up fetches only new messages from the last hour, F15). A DM already sent can't be recalled when its message is later deleted; it disappears from the inbox and **Why?**.
- A message whose text expired before it was processed (only possible when processing lagged by more than the server's text lifetime) is skipped, not judged.
- A bulk delete is handled as one delete per message (no new code path; covered through the same delete).

## DEV-22 remaining limitations
- Other setting changes, such as muting a topic, removing a keyword or new quiet hours, apply to new messages, not to a DM already queued. That DM was decided under the old settings and may still go out within its few seconds (or minutes, for a large fan-out). Quiet **mode**, pause, the delivery mode and the server's own settings are re-checked before sending.
- The critical rule at send time (incident or security alert, urgency ≥ 0.9) is written in the dispatcher as well as in the decision table; if the policy contract changes that threshold, both must change.
- P70 (DMs refused, then turned back on) is still to be checked on a real Discord account (U-75, U-76).

## DEV-23 remaining limitations
- The DM itself still carries the short *Why you're seeing this* line, not the full explanation; the full one is behind **Why?**.
- **Why?** doesn't say whether the one-line AI summary was shown in the DM; the DM marks it itself (*In short (AI)*), and the writer is never named as the decision-maker.
- Items the bot dropped without a decision (not opted in, can't see the channel) have no **Why?**: there is no decision to explain, and saying more could reveal a hidden message.

## DEV-24 remaining limitations
- A refused save means the member re-does their edit after the reload (the page doesn't merge the two changes).
- Discord's own select menus are built from current settings each time they open, but a menu left open for a long time can still save over a later web change; the check covers the web only.
- Adding or removing a single rule or kind isn't version-checked (it changes one item, not a whole section).
- Keyboard and screen-reader use is checked by hand only (W-28); there is no automated accessibility test.

## DEV-25 remaining limitations
- Web only; in Discord, `/attention inbox` stays per server, and there is no DM command.
- The combined digest goes out at the earliest of your digest times, so items from a server with a later time arrive earlier than they would on their own. Quiet hours don't apply to digests; they never did.
- Each page re-reads up to 500 recent decisions per server and re-checks each item. Fine for a handful of servers; many busy servers would make the page slower (not measured).
- Leaving a server hides its items here but doesn't delete them; they go with that server's retention, or with `/attention forget` there.
- The page shows items from several servers side by side. Only the member sees it, and only items they can still open, but a shared screen shows more at once than a single server's page.

## DEV-26 remaining limitations
- Only what the message says. "Asks you" needs an @mention and a request or task kind (the kind is detected by the rules, which can be wrong; it's labelled as such). A name written without @ ("owner: priya") is shown as written, never matched to a member. Deadlines aren't turned into dates or reminders.
- A follow-up isn't closed by a later reply ("done!"); only the member's own **Done** closes it.
- 14 days, and only while the message's decision and text are kept (the server's retention and text lifetime); after that it drops out.
- The timeline lists the messages the bot grouped into the incident; a related message it didn't group isn't shown.
- Web only; there are no Discord buttons for follow-ups.

## DEV-27 remaining limitations
- **External scheduled events** (a place, no channel) are skipped. Without a channel there's no Discord permission to decide who may see them, and guessing "everyone" could reveal a private event.
- Embed text and file names become part of the stored text: what an admin turns on is kept, shown in DMs and sent (redacted) to AI like message text. The DM preview may show embed lines after the message.
- Only **rich** embeds are read; an integration that posts other embed types isn't read. File names can be misleading; the files themselves are never opened.
- The new `SCHEDULED_EVENTS` intent is requested always (it isn't privileged); events are dropped unless the switch is on.
- Reactions, pins and voice are still not read.

## DEV-28 remaining limitations
- A snooze or temporary interest **ending** takes effect within 5 minutes (the rule index refresh); starting one is immediate.
- Snooze covers your own rules and kinds, not single watched topics or keywords. Mute or remove those, or use a temporary interest the other way round.
- Snooze, temporary interests and reminders are on the web only; in Discord only the "only in my digest" rule option is new.
- A reminder is one DM at the time you chose; it isn't repeated, and it doesn't turn a stated deadline into a date by itself.
- "Only in my digest" doesn't hold back a message that also matches an always-notify keyword, a notify-now rule or a mention, or that is critical.

## DEV-29 remaining limitations
- Search reads and decrypts the stored text of each recent item at query time (no search index, by design: no second copy of message text). It's fine for a handful of servers, but slower with many busy ones (not measured).
- Only text the bot still keeps can be searched; after a server's text lifetime (e.g. 24 h) an item is found only through its kind, topic, server or time.
- It searches the last 7 days, or saved items; there's no full-history search.
- Simple "contains" matching: no stemming, synonyms or spelling tolerance.
- Web only.

## DEV-30 findings and limits
- Meaning matching would catch many reworded messages the rules miss: rules recall 0.10 on reworded messages, embeddings 0.87. Today a member gets nothing from such messages unless Jev works or they add the words themselves.
- No method was adopted. Local fuzzy adds false matches. Embeddings add topics to many realistic messages and need the vendor review (R7), a per-message call or stored vectors, and a privacy and retention review.
- Measured on synthetic text written by one author; real chat may differ. Jev is still unmeasured.

## DEV-31 remaining limitations
- English only; there's no localization.
- The templates are fixed starting points written for typical roles, and a server's own topics aren't in them (members add those after). Templates using a topic that a server doesn't offer in the first 25 menu options drop it.
- Accessibility is checked by hand only (W-28, W-35); no automated accessibility or screen-reader test exists. Discord's own menus are as accessible as Discord makes them.

## Found while reviewing the live checklist (2026-12-23)
- ~~**No control for "skip a second notification when Discord already pings me".**~~ Resolved the same day: members can now choose **Also DM me when I'm @mentioned** (live cases F-24, U-102). The default is unchanged (skip).

## Found in the permission-coverage review (2026-12-23)
- ~~**Age-restricted (NSFW) channels are treated like any channel the member can view.**~~ Resolved the same day (owner's choice): excluded by default; the bot reads them only if a server admin turns them on, and a member hears about them only if they turned them on too (live cases P-67, S-29).

## Code organisation refactor (2026-12-23) remaining limitations
No behaviour change was intended, and the 596 tests confirm it for the backend and the Discord text. The reorganised web UI passed the type check and build, and a script found every visible text and label of the old components still there. It was **not clicked through in a browser**, so check the member and admin pages once (switch tabs with unsaved edits, the all-servers inbox, follow-ups) before relying on it. `Dispatcher` (473 lines) keeps its send checks inline.

## Spring Data JPA move (2026-12-23) remaining limitations
- **Native SQL tied to PostgreSQL:** 69 of 135 queries are native. They're still constants with bound parameters, so they're safe, but the app can't switch database without rewriting them.
- **A few more round-trips:** repository writes outside a transaction each get a short JPA transaction, and a web sign-in does one extra lookup before its insert.
- **Persistence-context care:**
  - bulk updates clear the JPA session, so new code must not rely on an entity loaded earlier in the same transaction after a bulk update;
  - nullable native parameters depend on Hibernate 7.4 binding typed nulls.
- **Same user behaviour, not yet run on Discord:** the 596 behaviour tests pass unchanged, but this hasn't been run live on Discord.
