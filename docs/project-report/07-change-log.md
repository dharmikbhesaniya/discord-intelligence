# 7. Change log

Every update to the application, oldest first. "P" numbers refer to [review findings](../plan/review-findings.md). Test counts are the full suite at that point.

## Documentation and planning

| Date | Commit | Change |
|---|---|---|
| 2026-11-26 | `5f397ee` … `a7ac03c` | Initial research docs, curated library, Discord policy gate, architecture for the native and bot tracks |
| 2026-12-06 | `dfd9f31` | Full chat archive review (duplicate branches reconciled); technical plan: plan README, bot blueprint, native blueprint |
| 2026-12-06 | `ed500a4` | Review of every document; 46 findings (P1–P46) applied: scoring spec fixes, missing validation checks, flows, acceptance gates, privacy and policy gaps |

## Milestones (2026-12-06)

| Milestone | Commit | What was added | Tests |
|---|---|---|---|
| **M0** Contracts and data | `33ca6de` | Scoring policy, schemas, lexicons, test server fixture, golden decision and understanding cases, 1,000-message synthetic corpus, checker (Python) | — |
| **M1** Skeleton | `136631e` | Java 21, Spring Boot 4.2, JDA 6.7, Spring Modulith; Discord connection with the planned intents; fail-fast on bad token or intents; `/admin status`; health endpoints | 13 |
| **M2** Configuration and opt-in | `6ed636d` | Database schema; `/admin setup` (on/off, channels, DMs, retention, safe concurrent edits); `/attention setup` with consent; topics, keywords, channels, events, notifications, profile, pause, resume, forget; audit log; member-left handling | 69 |
| **M3** Ingestion | `4d6d840` | Message journal (one row per revision); AES-256-GCM encryption with expiry and purge; ingestion checks; edits and deletes; threads and forums; catch-up after restart | 96 |
| **M4** Candidates and access | `e4ac439` | Compiled per-server rule index; candidates from topics, keywords, mentions, role mentions, @everyone, important channels; fail-closed access check including private threads | 121 |
| **M5** Decide and deliver | `93f66f8` | Rule-based understanding; incident clusters; decision table from the contract (39 golden cases); priority lanes; transactional outbox; dispatcher with send-time checks, rate limits, retries and dead letter; DMs with preview, link and "why" | 182 |
| **M6** Lifecycle | `384c990` | Daily digest; `/attention inbox`; `/attention why`; signed Useful / Not useful / Why? buttons; suggestions applied only on Apply; edit and delete handling; forget removes everything; removed servers purged | 201 |
| **M7** Optional AI model | `c026847` | Provider-neutral model interface; TypeSafe Jev client used only when the admin allows it and rules are unsure; redaction; schema checks; 800 ms timeout; circuit breaker; per-server budget; outages fall back to rules | 219 |
| **M8** Hardening and accuracy | `6f9d858` | Load, burst, fan-out, soak and chaos tests; concurrent dispatcher (P56); wall-clock timestamps (P55); metrics and 8 alert rules; security review; SBOM and vulnerability scan (P57); non-root container; accuracy work on a separate development set (P47); keyword-bot baseline beaten (P49); decision refinements (P50); edit escalation (P51); resolved-before-send (P52); mentions of non-members not stored (P53); limited mode and *Track this* (P54); SQL hardening (P58) | 234 |
| **M9** Submission | `6f9d858` | Implementation audit, demo script (test-backed), submission index | 235 |

## After the milestones

| Date | Commit | Change | Tests |
|---|---|---|---|
| 2026-12-06 | `9b17dfd` | Benchmark report with the 1-hour soak; load test records cancellation reasons; live Discord testing guide and webhook feed tool (`live_feed.py`); privileged-intent rule updated to Discord's June 2026 threshold | 235 |
| 2026-12-07 | `738b596` | **P59** combined urgent DMs: storm worst wait 67 s → 12 s; **first live run on Discord**; **P60** *Read all channels* mode with skip list and private-channel switch; compose passes the webhook and content settings; **P61** demo tests no longer depend on the time of day | 247 |
| 2026-12-07 | `08fb59b` | Bot-down alert fixed for the two scrape addresses (promtool test added); docs aligned with all-channels mode | 247 |
| 2026-12-11 | `05e7d45` | **P62** members' own rules: `/attention rules`, *Alert me like this*, *Describe in words* | 268 |
| 2026-12-11 | `05e7d45` | **P63** server-defined topics: `/admin topics`; extra topic menus for members | 268 |
| 2026-12-11 | `05e7d45` | **P64** admin-approved alert sharing: `/admin share`; summary-only DMs for members without channel access | 268 |
| 2026-12-11 | `05e7d45` | Metric `attention_candidates_no_access_total` (members matched but blocked by permissions), so live checks can prove filtering | 268 |
| 2026-12-11 | `05e7d45` | [Live test scenarios](../../bot/docs/live-test-scenarios.md): 103 manual cases (permissions by category, channel, role and member; every setting; rules; lifecycle; buttons) | — |
| 2026-12-11 | `05e7d45` | DMs: the headline and quoted text link to the exact message | 269 |
| 2026-12-11 | `05e7d45` | Docker restart policy for the bot (recovers from transient startup failures such as DNS) | 269 |
| 2026-12-11 | `05e7d45` | This project report and the standing documentation rule in `CLAUDE.md` | 269 |
| 2026-12-14 | `05e7d45` | Web dashboard UI (React + Vite) and REST API (`DashboardController`, `SpaForwardController`, `WebDashboardTests`) for server owners and members, with Discord OAuth2 sign-in and bot invite links | 273 |
| 2026-12-14 | `05e7d45` | Added opt-in `demo` Spring profile (`DemoMemberAccess`, `DemoWebEnvironment`) to preview Owner, opted-in Member, and New Member perspectives without Discord | 273 |
| 2026-12-16 | `05e7d45` | Web dashboard review (P65): dev sign-in refused next to a live Discord connection; health and metrics moved to private management port 8081; server list only queries the person's own servers; `*.tsbuildinfo` ignored; 17 web dashboard live-test cases | 276 |
| 2026-12-16 | `608c270` | **P66** understanding and decision quality: context rules (negation, severity markers, past events, hypotheticals, planned work, jokes, instruction-like text, suspected incidents), new vocabulary; replies and threads join their incident, cross-post detection, crowd confirmation; 60-case challenge set with tune, holdout and fresh holdout2 splits; raised accuracy floors; 12 live cases (I-01…I-12) | 283 |
| 2026-12-16 | `608c270` | **P67** members' own message kinds (name + words; follow, unfollow, remove) in Discord `/attention events`, the web Message Kinds card and `/attention profile`; a match counts like a followed kind (V9) | 289 |
| 2026-12-16 | `0fdc49b` | **P68** optional AI help with Claude (`claude-haiku-5-5`, Anthropic Java SDK): second opinion when rules are unsure (Jev kept as an alternative), matching by meaning to followed topics and own kinds, AI drafts for *Describe in words* (Discord and web), one-line summaries in DMs and the digest; one gate with budgets per feature and breakers per provider; new admin notice; env variables in `.env`/`.env.example`/Compose; live cases A-01…A-08 | 307 |
| 2026-12-17 | `0fdc49b` | **P69** Jev is the only decision model, the writer is Claude **or** ChatGPT: one Jev call per message for the second opinion and meaning match (yes/no per interest), Jev close calls at the DM line (held in the digest, settled after commit, never down for outages/mentions/always-rules, before quiet hours and caps), ChatGPT (`gpt-6-luna`) over the JDK HTTP client, daily ceilings per job and token counters, `ATTENTION_DECISION_MODEL` / `ATTENTION_WRITER_MODEL`, admin notice and web label rewritten (naming only the models in use); review fixes: a used-up daily ceiling can't stick the breaker, unexpected AI errors never escape, OpenAI timeout covers the whole answer | 346 |
| 2026-12-17 | `d100bcd` | [Live test scenarios](../../bot/docs/live-test-scenarios.md) reviewed and extended from 147 to **220** cases: server set-up and admin checks (S-11…S-18), security alerts, @everyone, requests to others, muted vs always, delivery edge cases and closed DMs, input checks, two servers, more rule, lifecycle, button, sharing, limited-mode and web cases, AI setup and failure cases (A-13…A-22), and a new operator section (O-01…O-07). New expected results for message outcomes were checked against the real pipeline first. Found bug **P70** (DMs never come back after one refused DM) | 346 |
| 2026-12-17 | `d100bcd` | **P70 fixed:** after Discord refuses a DM (the member's privacy setting), `/attention resume`, `/attention setup` or the web's new **I turned DMs back on** button let DMs and digests flow again; before, one refused DM silenced the member in that server for good | 347 |

## Database migrations

| Version | Adds |
|---|---|
| V1 | servers, policy, channels, enrollment, rules, audit |
| V2 | message journal |
| V3 | decisions, outbox, clusters, dead letter |
| V4 | feedback, digest, update DMs |
| V5 | wall-clock timestamps |
| V6 | combined DMs (`combined_into`) |
| V7 | channel scope (selected / all) |
| V8 | server topics, alert sharing, shared DM kind |
| V9 | members' own message kinds (`attention_rule` kind CUSTOM_KIND) |
| V10 | server-side web sessions (`web_session`, DEV-05) |
| V11 | incident identity: `event_cluster.entities`, `deniers`, `resolved_at` (DEV-09) |
| V12 | feedback reason `WRONG_CLASSIFICATION`, `feedback.undo` (DEV-15) |
| V13 | daily AI counts per day, job and server: `model_daily_usage` (DEV-18) |
| V14 | a member's cross-server choices: `member_preference` (combined digest, DEV-25) |
| V15 | a member's marks on follow-ups: `follow_up_state` (DEV-26) |
| V16 | optional message sources on `guild_policy` (embeds, attachment names, forum tags, scheduled events) and origin `SCHEDULED_EVENT` (DEV-27) |
| V17 | snooze and temporary interests on `attention_rule` (`snoozed_until`, `expires_at`, kind `TEMPORARY`, action `DIGEST`) and `reminder` (DEV-28) |
| V18 | a member's saved items: `saved_item` (references only, DEV-29) |
| V19 | age-restricted channels opt-in: `guild_policy.read_age_restricted`, `member_enrollment.age_restricted_opt_in` |


## Capability development and manual QA planning (2026-12-22)

| Date | Commit | Change | Tests |
|---|---|---|---|
| 2026-12-22 | `f48f0f5` | Chapters 10–11: 31 prioritized application improvements, 463 manual test specifications (including previously documented functional scenarios), multi-user and three-guild recipient matrix, regression, evidence and acceptance gates. Infrastructure and deployment excluded. | Documentation only; no new live or automated test execution |

| 2026-12-22 | `feb4c8d` | **DEV-01** additional delivery and digest eligibility checks, current source scope and revision, stale-summary prevention; three regression tests | 354 (verified in W-33) |

| 2026-12-22 | `1e9ac48` | **DEV-02** correct private-thread source classification; four mapper/scope regressions | 354 (verified in W-33) |
| 2026-12-22 | merge commit | Review of the branch (W-33): full suite, mutation check and load comparison run; report entries brought up to date; live case S-19 (private thread with *Skip private channels*); branch merged into `main` | 354 |
| 2026-12-22 | `75fe82d` | **DEV-03** conversation context stays in one place: when replies confirm an incident, the first report, its topics and the repliers come only from the same channel (and its public message threads) or the same private thread, never from a cross-posted copy elsewhere; live case I-13 | 356 |
| 2026-12-22 | `7de0107` | **DEV-04** shared alerts reveal only kind, channel, server and matching topics or followed kinds (no keyword, rule, own kind, meaning or mention, in the DM, **Why?** or suggestions, also for older rows); **Why?** re-checks the share and role; private threads in a shared channel aren't shared; live cases X-08, X-09 and an X-04 check | 363 |
| 2026-12-22 | `9a1caeb` | **DEV-05** web sessions kept on the server (Flyway V10 `web_session`): the cookie is a random token, sign-out and expiry revoke every copy of it (fixes R12); live admin rights, notification isolation and forged OAuth state pinned by tests; live cases W-22, W-23 | 370 |
| 2026-12-22 | `70a6bc4` | **DEV-06** wider AI redaction (typed @handles, phone numbers, more key and token shapes, private keys, links cut to their host; dates and times kept); AI summaries cached only as long as the server keeps text and dropped on delete or purge; AI off stops cached summaries; live cases A-23, A-24 | 376 |
| 2026-12-22 | `a1bde11` | **DEV-07** secret-handling audit (git history, settings, logs, startup failures, endpoints): nothing found; guard tests added; policy checklist brought up to date (Jev + Claude/ChatGPT, DEV-06 redaction, own secrets, no self-bots) with the token-reset item; test-server rules on consent and synthetic secrets. Token check: **not yet reset** | 379 |
| 2026-12-22 | `e4a60f4` | **DEV-08** an incident is resolved only by a plain, present statement (not negated, asked, planned, hoped, quoted, or alongside still-broken evidence); a resolved incident reopens only on a new incident report, not on small talk; live cases I-14, I-15 | 407 |
| 2026-12-22 | `5753ea0` | **DEV-09** two outages in one channel stay two incidents (told apart by the names they mention); denials don't count as confirmations; edits and older caught-up reports don't reopen a fixed incident (V11); found P71; live cases I-16, I-17 | 414 |
| 2026-12-23 | `076ab9f` | **DEV-10** DMs and Why? show the message's key facts as written (deadline, when, moved old → new, postponed, cancelled, explicit owner and action) and what a time leaves open; never guessed, never in shared alerts; live cases U-47, F-15 | 433 |
| 2026-12-23 | `9ddc9ba` | **DEV-11** 12 ready-made, opt-in kinds (jobs, internships, scholarships, opportunities, hackathons, offers, maintenance, status updates, meeting changes, resolved incidents, moderation, PR reviews) added in one click in `/attention events` and on the web; security training no longer classified as a security alert; live cases U-48, W-24 | 439 |
| 2026-12-23 | `4cf1e7b` | **DEV-12** language coverage: Unicode normalisation; links, code samples and quoted old messages ignored when the message has its own words; romanised Hindi/Gujarati incident, negation and past phrases; common typos; "still down"/"<service> down" (fixes P71). **P72 fixed:** DEV-11's `/attention events` preset handler didn't compile from a clean build. Live cases I-18, I-19 | 457 |
| 2026-12-23 | `3b27553` | **DEV-13** decision contract pinned at every band edge (0.449/0.450, 0.649/0.650, 0.849/0.850, half-up rounding) and for always-notify vs Quiet mode, hourly limit, caught-up messages and cooldown, Important-only with critical, low-confidence critical (51 cases, Java + Python); mute and ignore beat an always keyword. No behaviour change | 470 |
| 2026-12-23 | `917d5fa` | **DEV-14** members' own rules: the same rule twice is refused; a rule that a never rule, mute or ignored channel would silently overrule (or that would silence another rule or an always keyword) shows a ⚠️ warning on draft and save, in Discord and on the web; live cases R-16, W-25 | 474 |
| 2026-12-23 | `d578a96` | **DEV-15** feedback: new reason *Wrong kind or urgency* (recorded, changes nothing); an applied suggestion can be undone exactly with one click, in Discord and on the web (V12); live cases F-16, F-17, W-26 | 477 |
| 2026-12-23 | `9118b8a` | **DEV-16** AI close calls: never for a critical alert; Jev asked on separate bounded workers so no message waits (busy → rules' outcome); a held item stays out of the digest while judged and falls back to it after 2 minutes; a late answer can't add a DM to a digested item (closes R18); live case A-25 | 482 |
| 2026-12-23 | `f9a7d6e` | **DEV-17** the bot checks each AI key privately at startup and every 6 hours (working / key rejected / unreachable) and shows it in the log, `/admin status` and the web admin page; a rejected key is no longer called. Real keys: Jev rejected (HTTP 401), ChatGPT working. Live cases A-26, O-08 | 489 |
| 2026-12-23 | `86c5fb6` | **DEV-18** AI spending rules: daily ceilings counted in the database (a restart doesn't reset them, V13), one server may use at most half of each ceiling, at most 4 calls at once per AI service (beyond it skipped, the rules decide), summaries get their own 6 s timeout; live cases A-27, A-28 | 493 |
| 2026-12-23 | `7672bcd` | **DEV-19** large fan-outs: everyone up to 1000 members is decided normally; DMs go out in batches of 200, one batch a minute (**Why?** says so); past 1000 inbox only. Closes P48 / R3 | 500 |
| 2026-12-23 | `df3bece` | **DEV-20** digests and combined DMs always fit Discord's 2,000 characters: digest shows what fits and counts the rest (P73: a digest of 9+ items never arrived), combined DMs keep unfitting items queued, many-line DMs quoted plainly, safe digest/inbox text, one failing digest no longer stops the others; live cases F-18, F-19 | 509 |
| 2026-12-23 | `e6911f4` | **DEV-21** message lifecycle: a message journaled without text is never decided later as if it had text (P74); duplicates, edit-to-calm before sending, late older edits, deletes and bulk deletes now covered end to end; live cases L-13, L-14 | 514 |
| 2026-12-23 | `542e517` | **DEV-22** a member's switch to Digest only or Important only now applies to DMs already queued (moved to the digest, P75); pause/resume/forget across two servers and leave/rejoin covered end to end; live cases U-94, U-95 | 518 |
| 2026-12-23 | `86f1c63` | **DEV-23** **Why?** says what really happened to the DM (sent, combined, on its way, not sent and why, refused) instead of always *notified right away* (P76); held-back items say *it would have been a DM, but …*; Discord ping vs bot DM explained; every reason has words; live cases F-20, F-21 | 545 |
| 2026-12-23 | `4a9ddb4` | **DEV-24** the web refuses (409, plain reason, page reloads) a settings save from a page loaded before a change made in Discord or another tab, instead of silently undoing it (P77); live cases W-27, W-28 | 546 |
| 2026-12-23 | `e1abcbc` | **DEV-25** web **All servers inbox** (filters: server, kind, what happened, since; unavailable servers named) and an optional **combined digest** (one DM, heading per server; V14 `member_preference`); live cases W-29, W-30 | 552 |
| 2026-12-23 | `5372935` | **DEV-26** web **Follow-ups**: requests that @mention you, stated deadlines, action items and changes (as written, nothing guessed; Done / Dismiss / Reopen are yours; V15) and **timelines** of incidents you were alerted about (reported → fixed, only messages you can open); live cases W-31, W-32 | 560 |
| 2026-12-23 | `d580fdf` | **DEV-27** four optional message sources, each off until an admin turns it on (`/admin setup`, web, `/admin status`; V16): **embed text** (rich embeds only), **attachment file names**, **forum post tags**, **scheduled events** (create / move / cancel; external events skipped; new intent `SCHEDULED_EVENTS`); live cases S-20, S-21 | 572 |
| 2026-12-23 | `5cf7a43` | **DEV-28** your own timing controls: **snooze** a rule or kind, **temporary interests** (a topic or keyword for 1–30 days), rule priority **only in my digest** (never a DM by itself; critical still interrupts), **remind me** on follow-ups (your time zone; cancelled if deleted or cancelled; waits out quiet hours; none in Quiet mode); V17; live cases F-22, F-23 | 579 |
| 2026-12-23 | `3c53506` | **DEV-29** web **search** in the All servers inbox (text and topic, only items you can open and text still kept) and **saved items** (references only; kept past 7 days while the message exists; gone when deleted, hidden or forgotten; V18); live cases W-33, W-34 | 584 |
| 2026-12-23 | `0267eb5` | **DEV-30** meaning matching measured on a new frozen held-out set (`contracts/semantic`): rules F1 0.226, local fuzzy 0.395 (more false matches), OpenAI embeddings 0.690 (more corpus false topics); nothing adopted, nothing stored; offline benchmark pinned in the suite, live embeddings test on request (tag `live`) | 586 |
| 2026-12-23 | `588652b` | **DEV-31** guided setup templates (Developer, Designer, Moderator, Founder, Student) in `/attention setup` and web onboarding, pre-fill only, opt-in stays explicit; accessibility fixes (pressed state on toggles, named topic groups, always-on live region for notices); English only; live cases U-96, W-35 | 590 |
| 2026-12-23 | `8ddbd02` | Live test scenarios reviewed again: 16 cases added for features without one (forum tags, link previews and non-allowed bots, private scheduled events, stale admin edit, kind snooze, temporary topic, DEV-13 observations, Important only while queued, Discord digest-only rule, bulk delete, native-ping follow-up, dismiss and reminder after edit, combined digest with DMs off, DEV-01 AI timing, token reset); 5 rows' broken table columns fixed; account D added so cases needing a second opted-in member can be run (checklist 270 → 286) | 590 |
| 2026-12-23 | `37278b1` | New member setting **Also DM me when I'm @mentioned** (`/attention notifications` button, web Delivery switch): turns off the default "skip the bot DM when Discord already pinged"; **Why?** says where to change it; live case U-102 | 593 |
| 2026-12-23 | `b68913b` | Live test scenarios: permission and channel coverage review: 19 cases in a new §1.7 (role order, deleted role, a role deny beating @everyone, category-level member deny, Read Message History, stage, voice without Connect, age-restricted, public thread in a private channel, archived thread, removed from private thread, role and @here mentions without access, access gained after posting, kick/ban, channel and category deleted, two members with different access) plus S-26…S-28 (new channels per scope mode, no categories in the picker, Administrator); checklist 287 → 309 | 593 |
| 2026-12-23 | `93c5e7d` | Age-restricted (NSFW) channels **excluded by default**: read only if a server admin turns them on, and only members who turned them on too hear about them; turning either off cancels waiting DMs and hides the items (V19); live cases P-67 (updated), S-29 | 596 |
| 2026-12-23 | `222a6e0` | Refactor step 1 (no behaviour change): shared `SafeText` escaping (7 copies → 1), one cross-server decision scan, one web member-and-opted-in check (17 pairs), `Sources.toggle` for the admin source buttons. 596 tests, 0 failures, 1 skipped. |
| 2026-12-23 | `649e6f7` | Refactor step 2 (no behaviour change): large Java files split by responsibility: member web service → core, settings, inbox, checks and views; `/attention` handlers vs `AttentionViews`; `ProfileTimingService` (snoozes, temporary interests) out of `ProfileService`; `TokenBucket` out of `Dispatcher`. Every main file under 500 lines. 596 tests, 0 failures, 1 skipped. |
| 2026-12-23 | `188f175` | Refactor step 3 (tests only): `TestMessages.live` and `TestData.reset` helpers replace 19 message constructions and 25 reset blocks; `WebDashboardTests` → `WebTestSupport` + member settings, member inbox, session and admin classes; `AiHelpTests` → `AiTestSupport` + matching, close-call and summary classes. Same tests: 596, 0 failures, 1 skipped. |
| 2026-12-23 | `7857f9b` | Refactor step 4 (web UI, no visible change): `features/member` and `features/admin` (one file per tab plus a state hook), `features/inbox`, `features/followups`, `shared/` components, `api/`, `types/` and `styles/` split by area; largest UI file 316 lines (was 1,871). Step 5: Python tools already within limits, unchanged. 596 tests, 0 failures, 1 skipped. |
| 2026-12-23 | `61c095f` | Data access moved to **Spring Data JPA** (part 1: guild, audit); Hibernate validates entities against the Flyway schema; the policy update no longer builds SQL text. 596 tests, 0 failures, 1 skipped. |
| 2026-12-23 | `1365cd5` | JPA part 2: inbox (saved items, reminders, follow-ups, feedback), web sessions, AI daily usage; web DTOs split into `CommonDtos`, `MemberDtos`, `InboxDtos`, `AdminDtos` (same JSON). |
| 2026-12-23 | `6d4b8da` | JPA part 3: enrollment, member preferences, profile rules, server topics. |
| 2026-12-23 | `4d63e9d` | JPA part 4: message journal, decisions, incident clusters, delivery outbox, dead letters; the dispatcher's atomic claim stays one `for update skip locked` statement; cluster scope is fixed query variants instead of built SQL. |
| 2026-12-23 | `0a9e02a` | **SQL-injection guard** `SqlSafetyTests` (no raw JDBC, no built queries, no SpEL in main code). 599 tests, 0 failures, 1 skipped. |
| 2026-12-23 | this commit | Duplication review: shared query parts as constants in the cluster and outbox repositories; `AiConfig` (AI settings read once instead of in 3 classes); `DemoIds` (16 demo ids and names in one place); tests: `TestMessages.OUTAGE` (26 copies → 1) and `WebTestSupport.send` (39 requests). 599 tests, 0 failures, 1 skipped. |
