# 9. Work log

One entry per work session that changed something, oldest first. New entries go **at the bottom**, using the template below. Required by [CLAUDE.md](../../CLAUDE.md).

## Template

```markdown
### W-<n> · <YYYY-MM-DD> · <short title>
- **Request:** <what was asked, in the user's words or a close paraphrase>
- **Situation:** <what was true before; the problem or need>
- **Use case:** <who benefits and how>
- **Steps taken:** <what was changed, area by area / file by file>
- **Output:** <what now exists or behaves differently; concrete examples>
- **Scenarios covered:** <cases that now work, including edge and failure cases>
- **Verification:** <tests run with counts, live checks, numbers measured; or "not verified" and why>
- **Pros / cons / limits:** <trade-offs of this change>
- **Status:** <committed `<hash>` / not committed; open items>
```

---

### W-1 · 2026-11-26 · Research and first architecture
- **Request:** collect the research on Discord attention and intelligence and outline the architecture.
- **Situation:** ideas existed only in long chat transcripts.
- **Use case:** a shared, citable basis for the project.
- **Steps taken:** added the chat archive, a curated research library, a Discord policy gate, architecture documents for the native feature (Phoenix-aligned performance) and the bot MVP.
- **Output:** `docs/chatGPT/`, `docs/library/`, `docs/architecture/`, `docs/report/master-index.md`.
- **Scenarios covered:** —
- **Verification:** document review only.
- **Pros / cons / limits:** broad coverage; chats contained duplicate branches, handled in W-2.
- **Status:** committed `5f397ee` … `a7ac03c`.

### W-2 · 2026-12-06 · Review of the entire chat archive
- **Request:** "review this entire chat… many duplicate conversations because I branched… one is a bot for Discord (outside system), the second is Discord's built-in intelligence… don't change existing files, create new ones."
- **Situation:** many overlapping, branched conversations mixing two different products.
- **Use case:** one clear account of what was decided, separating the bot from the native feature.
- **Steps taken:** read every chat; reconciled duplicates; wrote a crosswalk and a full review. Existing files were left untouched.
- **Output:** `docs/review/full-chat-review.md`, `docs/review/conversation-crosswalk.md`.
- **Scenarios covered:** both tracks separated; duplicates mapped.
- **Verification:** cross-checked against the transcripts.
- **Pros / cons / limits:** new files only, as asked.
- **Status:** committed `dfd9f31`.

### W-3 · 2026-12-06 · Full technical plan
- **Request:** "gather all the resources and make a list of how the tech works, the pieces, how many microservices, the application flow, all validation checks, how to make it near real time… each and every detail."
- **Situation:** no implementable plan.
- **Use case:** a blueprint the bot (and later the native feature) can be built from.
- **Steps taken:** wrote the plan README (scoring spec, milestones) and the bot and native technical blueprints: modules, flows F1–F16, the validation catalogue, data model, latency budget, acceptance gates.
- **Output:** `docs/plan/README.md`, `bot-technical-blueprint.md`, `native-technical-blueprint.md`.
- **Scenarios covered:** all application flows and failure modes on paper.
- **Verification:** self-review; then W-4.
- **Pros / cons / limits:** one modular application instead of microservices (simpler, cheaper); native track remains design-only.
- **Status:** committed `dfd9f31`.

### W-4 · 2026-12-06 · Review every document and apply fixes
- **Request:** "review all the things… if anything needs to be improved or added, do it"; then "apply the fixes and commit"; "merge into main and push".
- **Situation:** the plan had gaps and inconsistencies.
- **Use case:** a correct plan before building.
- **Steps taken:** reviewed every document; recorded findings P1–P46; fixed the plan docs.
- **Output:** `docs/plan/review-findings.md`; corrected plan and blueprints.
- **Scenarios covered:** scoring edge cases, missing validation checks, privacy and policy gaps.
- **Verification:** findings cross-referenced to the fixed sections.
- **Pros / cons / limits:** —
- **Status:** committed `ed500a4`; merged into main and pushed.

### W-5 · 2026-12-06 · Build milestones M0–M7
- **Request:** "start building M0 in the bot folder", then "commit and push, then start M<n>" for each milestone.
- **Situation:** plan ready, no code.
- **Use case:** a working bot.
- **Steps taken:** one milestone per step. Details in [change log](07-change-log.md):
  - M0: contracts and data.
  - M1: skeleton.
  - M2: configuration and opt-in.
  - M3: ingestion.
  - M4: candidates and access.
  - M5: decide and deliver.
  - M6: lifecycle.
  - M7: optional AI model.
- **Output:** the bot in `bot/`; commands `/admin`, `/attention`.
- **Scenarios covered:** flows F1–F15, gates 1–7.
- **Verification:** tests per milestone, 13 → 219; mutation checks on safety controls.
- **Pros / cons / limits:** rules first, AI optional; the real Jev comparison needs an API key.
- **Status:** committed and pushed `33ca6de` … `c026847`.

### W-6 · 2026-12-06 · M8 and full verification
- **Request:** "make sure everything is implemented as per the plan and working as expected… accuracy and performance benchmark very high… if anything is missing, implement it… we want an end product."
- **Situation:** M0–M7 done; hardening, accuracy and evidence missing.
- **Use case:** a product backed by measured quality.
- **Steps taken:**
  - **Performance and robustness:** load, burst, fan-out, soak and chaos tests; concurrent dispatcher; wall-clock timestamps.
  - **Accuracy:** a separate 106-case development set; classifier improvements; decision refinements; beat the keyword baseline.
  - **Missing features:** V-DEC-10, V-PRIV-04, limited mode and *Track this*.
  - **Operations and security:** metrics and alerts; security review; SBOM and scan; container.
  - **Paperwork:** implementation audit; demo script backed by `DemoScriptTests`; submission index.
- **Output:** M8 and M9 complete; findings P47–P58.
- **Scenarios covered:** gates 8–10; F16.
- **Verification:** 234–235 tests; corpus reach 94.5 %; push precision 0.902 vs 0.515; decision p95 5 ms.
- **Pros / cons / limits:** accuracy measured on synthetic data.
- **Status:** committed `6f9d858`.

### W-7 · 2026-12-06 · Benchmark report and live-testing research
- **Request:** "finish the benchmark report then commit and push; and research how we can integrate this bot for testing in Discord."
- **Situation:** the soak was running; no live testing method.
- **Use case:** published performance numbers; a safe way to test on a real server.
- **Steps taken:** wrote the benchmark report with the 1-hour soak; recorded why queued DMs were cancelled; researched Discord's rules (no self-bots, privileged-intent threshold now 10,000 users); wrote the live-testing guide and `live_feed.py` (webhook feed).
- **Output:** `bot/docs/benchmark-report.md`, `bot/docs/live-testing.md`, `bot/tools/live_feed.py`.
- **Scenarios covered:** load, soak, storm; live sessions S1–S9.
- **Verification:** soak 363,000 messages with flat memory; feed tested against a fake webhook server.
- **Pros / cons / limits:** found the storm queueing problem (P59).
- **Status:** committed `9b17dfd`.

### W-8 · 2026-12-07 · Combine queued urgent DMs (P59)
- **Request:** "implement P59: combine queued urgent DMs".
- **Situation:** with several urgent messages per second for one member, DMs queued at one per 5 s (worst wait 67 s).
- **Use case:** during an incident storm members get every update quickly without spam.
- **Steps taken:** the dispatcher claims a member's other queued DMs, re-checks each, and sends them in one DM ("Also urgent (N more)", up to 5); V6 `combined_into`; fixed a parallel-claim race.
- **Output:** one DM per 5 s carrying all waiting items.
- **Scenarios covered:** combined after the gap; together right away; a deleted item left out; a failed send returns items to the queue; the length limit.
- **Verification:** 240 tests; worst wait 67 s → 12.2 s; 393 items in 236 DMs.
- **Pros / cons / limits:** same-server only; up to 5 extra per DM.
- **Status:** committed `738b596`.

### W-9 · 2026-12-07 · First live run on Discord
- **Request:** "run this project and do a live test… production, not test cases."
- **Situation:** never run against real Discord.
- **Use case:** prove it works for real.
- **Steps taken:**
  - Ran the production stack (bot, PostgreSQL, Prometheus); verified health, migrations, metrics, alerts and fail-fast.
  - The user provided the token: intents had to be enabled, then the bot was invited and set up.
  - Diagnosed "no DM" with the ingestion counters: the messages were posted outside the included channel.
- **Output:** live DMs.
- **Scenarios covered:** included channel; own message ignored; out-of-scope channel ignored.
- **Verification:** live DM in 2.7 s, decision in 38 ms.
- **Pros / cons / limits:** the token was pasted in chat, so it must be reset (R10).
- **Status:** compose changes committed in `738b596`.

### W-10 · 2026-12-07 · Read all channels (P60)
- **Request:** "make it so that in any channel I send a message, everyone receives properly, based on whether the user has access."
- **Situation:** only up to 25 hand-picked channels were read.
- **Use case:** cover the whole server without picking channels.
- **Steps taken:** V7 channel scope; *Read all channels*, a skip list and a private-channel switch in `/admin setup`; privacy detection from Discord (@everyone can't see means private); catch-up over all channels in scope.
- **Output:** messages in any channel the bot can see are considered; each member is checked for access.
- **Scenarios covered:** unselected channel read; skipped channel never read; private only when allowed; unknown privacy treated as private.
- **Verification:** 247 tests; live: channel never selected → DM in 1.2 s; the reverse direction in 1.8 s.
- **Pros / cons / limits:** stores (encrypted) all messages while anyone is opted in; private channels should stay off on real servers (R11).
- **Status:** committed `738b596`.

### W-11 · 2026-12-07 · Check everything against the docs
- **Request:** "check that everything works properly and that the docs say everything was properly implemented."
- **Situation:** many changes since the last audit.
- **Use case:** docs that are true.
- **Steps taken:** scripted check that every test, class, setting and command named in the docs exists; checked links; checked the live stack. Found and fixed the bot-down alert firing when only one of two scrape addresses answers; added a promtool test.
- **Output:** docs aligned; alert fixed.
- **Scenarios covered:** container vs host scrape targets.
- **Verification:** promtool test passes; 0 missing references; 0 broken links.
- **Pros / cons / limits:** —
- **Status:** committed `08fb59b`.

### W-12 · 2026-12-07 · Button test (Why / Not useful)
- **Request:** "test the Why and Not useful buttons on the DM".
- **Situation:** needs clicks from the user's account.
- **Use case:** confirm feedback works live.
- **Steps taken:** started a 30-minute monitor of feedback and settings changes and gave step-by-step instructions.
- **Output:** no clicks happened during the window.
- **Scenarios covered:** —
- **Verification:** **not verified live**; covered by automated tests (`LifecycleTests`).
- **Pros / cons / limits:** —
- **Status:** open: run cases F-01…F-09.

### W-13 · 2026-12-11 · Own criteria, server topics, admin sharing (P62–P64)
- **Request:** "users should be able to say: I want this type of message alert… add criteria… options can't cover everything, improve that"; "QA access but not prod: same alert in prod doesn't reach me — make sure of this". The user chose admin-approved sharing and all four criteria options.
- **Situation:** only fixed lists; no access meant no alert, with no admin option.
- **Use case:** members describe exactly what they want; servers add their own vocabulary; admins can tell a role about urgent problems in channels it can't open.
- **Steps taken:**
  - **Profile:** `CustomRule`, rule storage, `TopicCatalog`; V8 tables.
  - **Matching and decisions:** rule index and matching in candidates; the decision engine handles rules and sharing.
  - **Delivery:** the dispatcher sends summary-only shared alerts; **Why?** explains shared alerts.
  - **New `rules` module:** `/attention rules`, *Alert me like this*, *Describe in words*, `/admin topics`.
  - **Admin and members:** `/admin share`; server topics in the member topic menus.
- **Output:** see [capabilities §2.4, §2.5, §2.9](02-capabilities.md).
- **Scenarios covered:**
  - rules with words in a channel, all words, kind plus channel, and never;
  - validation and the 20-rule limit;
  - forget;
  - drafts from text and from examples, with hidden channels not resolved;
  - server topic add, validation and remove;
  - sharing off, on, urgent-only, revoked before send, other roles.
- **Verification:** 268 tests; a mutation check of the urgent-only guard fails as expected.
- **Pros / cons / limits:** plain-language drafts are keyword-based (always shown for editing); sharing reveals summaries by design (R9).
- **Status:** committed `05e7d45`.

### W-14 · 2026-12-11 · Validate access by category, channel, role and member
- **Request:** "QA/prod was the demo; validate based on the channel and its category: if the user has access they receive, if not they don't."
- **Situation:** access checks existed but "no DM" couldn't be told apart from "didn't match".
- **Use case:** prove permission filtering live.
- **Steps taken:** added the metric `attention_candidates_no_access_total` (with a test); redeployed; started a live monitor; gave the category/role/member test plan.
- **Output:** the operator can see "blocked by permissions" per message.
- **Scenarios covered:** P-01…P-22 (planned).
- **Verification:** the automated test asserts the counter; live run pending the tester.
- **Pros / cons / limits:** —
- **Status:** committed `05e7d45`.

### W-15 · 2026-12-11 · Live test scenario list
- **Request:** "list all scenarios: category, channel, role and user level permissions, then user settings: preferences, chosen categories, criteria… so we can test them one by one, in one md file."
- **Situation:** scenarios were spread over several docs.
- **Use case:** one checklist a tester can work through.
- **Steps taken:** wrote 103 cases; checked each expected result against the scoring rules and corrected wrong ones (a topic alone, an important channel alone or a followed kind alone doesn't send a DM; 15-minute merge; digest contents).
- **Output:** `bot/docs/live-test-scenarios.md`.
- **Scenarios covered:** permissions (P), server (S), member (U), rules (R), lifecycle (L), feedback (F), optional features (X).
- **Verification:** expected results reasoned from the policy and code; links checked.
- **Pros / cons / limits:** M-CRIT sits exactly at the DM threshold (0.85), which makes it fragile.
- **Status:** committed `05e7d45`.

### W-16 · 2026-12-11 · Click a DM to open the message; restart policy
- **Request:** "when I click the message it should take me to where the message is."
- **Situation:** only the **Open message** button linked to the message; clicking the channel name opens the channel.
- **Use case:** jump straight from the alert to the conversation.
- **Steps taken:** the DM headline and quoted text are now links to the exact message (brackets and mentions neutralised); test added. Docker `restart: unless-stopped` after a transient DNS failure stopped the bot.
- **Output:** clickable DM text.
- **Scenarios covered:** link injection blocked; shared alerts stay unlinked.
- **Verification:** 269 tests; the bot redeployed and connected.
- **Pros / cons / limits:** old DMs keep the old format.
- **Status:** committed `05e7d45`.

### W-17 · 2026-12-11 · Project report and documentation rule
- **Request:** "write a rule: whenever the AI does anything, write the use case, situation, output, scenario, steps… for the report: what we are doing, capabilities, pros and cons… in a dedicated folder; don't miss a single case."
- **Situation:** knowledge spread over engineering docs; no rule to keep a report current.
- **Use case:** a complete report for reviewers that stays up to date automatically.
- **Steps taken:** added `CLAUDE.md` with the mandatory reporting rule; wrote `docs/project-report/`: overview, capabilities, use cases, how it works, quality, pros/cons/risks, change log, operations, this work log.
- **Output:** this folder.
- **Scenarios covered:** —
- **Verification:** numbers copied from this session's runs (269 tests) and the dated benchmark and live results; links checked.
- **Pros / cons / limits:** it relies on the rule being followed; detailed engineering docs remain the source of truth for specifics.
- **Status:** committed `05e7d45`.

### W-18 · 2026-12-14 · Web UI and REST dashboard for server owners and members
- **Request:** "build web ui here for user and server ownar like other have user can configar there own stuff and owner can update setting and all for the server coz after all we have to give user access to add this bot in there own server and other user can use it"
- **Situation:** `bot/src/main/java/app/attention/web/` contained draft auth/session/OAuth and split member/admin service classes alongside an unused `DashboardService`, but had no REST `DashboardController`, no SPA route forwarding, no env wiring in `application.yml`/`compose.yaml`, and no frontend UI in `src/main/resources/static/`.
- **Use case:** server owners can invite the bot to their Discord servers via OAuth2, configure server-wide policy, channels, custom topics, role sharing, and view the audit log; server members can opt in, configure personal topics/keywords/channels/rules/schedule, inspect their 7-day inbox, apply feedback suggestions, or delete their data.
- **Steps taken:**
  - Removed duplicate unused `DashboardService.java`; added `feedbackReasonOptions` to `DashboardDtos.MemberWorkspaceResponse` and `MemberDashboardService`.
  - Created `DashboardController.java` exposing `/api/servers`, `/api/servers/{guildId}/member/**`, and `/api/servers/{guildId}/admin/**` with session and CSRF header enforcement (`X-Requested-With: AttentionWeb`).
  - Created `SpaForwardController.java` to forward `/servers/**` deep links to `/index.html`.
  - Added `attention.web.*` properties to `bot/src/main/resources/application.yml` and `bot/compose.yaml`.
  - Built a React 19 + TypeScript + Vite SPA in `bot/web-ui/` (`LandingPage`, `ServerHub`, `MemberWorkspace`, `AdminWorkspace`, `TopBar`, typed `api.ts`), bundling into `bot/src/main/resources/static/`.
  - Added `WebDashboardTests.java` covering SPA routing, CSRF/auth, member opt-in/preferences/rules/forget, and server owner policy/optimistic-lock/topics/sharing/access guards.
- **Output:** full web dashboard served by Spring Boot on port 8080 (`npm run build` produces `static/index.html` and `static/assets/*`), with Discord OAuth2 sign-in, per-server bot invite links, and separate Member & Server Owner workspaces.
- **Scenarios covered:** unauthenticated landing + OAuth login/invite; local dev sign-in; non-member `403`; non-manager admin block `403`; member hidden-channel rejection; Mute-wins topic warning; custom rule proposal/save/delete; pause/resume/forget; admin bot-access validation; stale policy `409 Conflict`; `@everyone` share rejection.
- **Verification:** `cd bot/web-ui && npm run build` (`tsc -b && vite build`, 0 errors); `cd bot && ./mvnw test` (273 tests, 0 failures, 1 skipped real-Jev test); `python3 bot/tools/check_contracts.py` (`ALL CHECKS PASSED`).
- **Pros / cons / limits:** single-JAR deployment with no separate frontend server needed; OAuth guild lists are cached in-memory per session (`WebSessionService`), so after restarting the bot or joining a new server via invite, active servers update from live JDA while OAuth `invitableServers` refreshes on next OAuth login; live Discord OAuth2 callback in a real browser was not run in this session (verified up to redirect/cookie/MockMvc).
- **Status:** committed `05e7d45`.

### W-19 · 2026-12-14 · Demo preview profile and live server launch
- **Request:** "run the application proparly i want to see ui from owen and user both praspective"
- **Situation:** running without Discord OAuth2/bot credentials returned empty guild/member snapshots from `JdaDiscordDirectory`, and port `5432` on this host was already occupied by `extract-dev-postgres-1`.
- **Use case:** let reviewers and developers inspect the Web UI from both the Server Owner and Regular Member perspectives locally against a real PostgreSQL database.
- **Steps taken:**
  - Added `@Profile("demo")` `@Primary` [DemoMemberAccess.java](../../bot/src/main/java/app/attention/authorization/DemoMemberAccess.java) and [DemoWebEnvironment.java](../../bot/src/main/java/app/attention/web/DemoWebEnvironment.java) seeding two servers (`Acme Engineering`, `Design & Product Guild`), three personas (`1001` Owner, `1002` opted-in Member, `1003` new Member), server topics, role sharing, custom rules, and three pipeline-processed inbox messages (with empty `clientId` so no placeholder Discord invite link is rendered).
  - Documented `DISCORD_CLIENT_ID`, `DISCORD_CLIENT_SECRET`, `WEB_REDIRECT_URI`, and `WEB_DEV_LOGIN_ENABLED` in `bot/.env.example`.
  - Started `postgres:17` (`attention-demo-pg`) on port `5433`, packaged `attention-bot-0.1.0-SNAPSHOT.jar`, and launched the server on port `8080` in `demo` mode.
  - Attempted automated Chrome verification via the `browser` subagent; Chrome remote debugging was not active (`DevToolsActivePort` missing).
- **Output:** live Web UI running at `http://localhost:8080` with PostgreSQL on `localhost:5433`.
- **Scenarios covered:** Owner (`1001`) Server Settings + Personal Alerts across two servers; Member (`1002`) Personal Alerts with hidden `#exec-private` filtered out, custom rule, schedule, and 3 inbox items; New Member (`1003`) consent onboarding.
- **Verification:** `python3 bot/tools/check_contracts.py` (`ALL CHECKS PASSED`), `./mvnw test` (273 tests, 0 failures, 1 skipped), `ModularityTests` passed; live browser automation blocked by Chrome remote debugging not being enabled.
- **Pros / cons / limits:** active only under `--spring.profiles.active=demo`; default production behavior is unchanged.
- **Status:** committed `05e7d45`.

### W-20 · 2026-12-14 · Clarify OAuth2 secret requirement and launch live with bot/.env
- **Request:** "you can see those all thing in the env file so set proparly" / "Discord OAuth2 not configured (set DISCORD_CLIENT_ID and DISCORD_CLIENT_SECRET fix this also proaprly"
- **Situation:** `bot/.env` contained `DISCORD_BOT_TOKEN`, `CONTENT_KEY`, and `ATTENTION_DISCORD_ENABLED=true`, but `DISCORD_CLIENT_SECRET` was blank, so `LandingPage` displayed `Discord OAuth2 not configured (set DISCORD_CLIENT_ID and DISCORD_CLIENT_SECRET)` even though the bot's live JDA connection already provides the Application ID.
- **Use case:** accurate onboarding status in the Web UI and immediate usability with `bot/.env`.
- **Steps taken:**
  - Updated `bot/web-ui/src/components/LandingPage.tsx` to detect when `botInviteUrl` (Application ID) is already resolved and display a clear info notice stating that only `DISCORD_CLIENT_SECRET` and the `OAuth2 → Redirects` callback URL are needed in `bot/.env` / Discord Developer Portal, while pointing to Local Development Sign-In when enabled.
  - Added `DISCORD_CLIENT_ID=`, `DISCORD_CLIENT_SECRET=`, `WEB_REDIRECT_URI`, and `WEB_DEV_LOGIN_ENABLED=true` to `bot/.env` (git-ignored) and launched the live Spring Boot server against `attention-live-pg` (`localhost:5433`) connected to Discord.
- **Output:** live bot connected to Discord (`Finished Loading!`, commands registered in guild `1310637306432061440`), **Add Bot to Your Server** active, and **Local Development Sign-In** ready.
- **Scenarios covered:** live bot connected without `DISCORD_CLIENT_SECRET`; accurate setup guidance on the landing page.
- **Verification:** `npm run build` (`0` errors); `python3 bot/tools/check_contracts.py` (`ALL CHECKS PASSED`); `cd bot && ./mvnw -B package` (`273` tests, `0` failures, `1` skipped).
- **Pros / cons / limits:** Discord's OAuth2 `/oauth2/token` exchange still requires `DISCORD_CLIENT_SECRET` copied from the Developer Portal by the app owner.
- **Status:** committed `05e7d45`.

### W-21 · 2026-12-16 · Review of the web dashboard; hardening
- **Request:** "continue pending things, and I also have created web, so look at that also properly."
- **Situation:** a web dashboard had been added (W-18–W-20: Discord sign-in, member and server-owner workspaces, REST API, React/Vite frontend, demo profile), not yet reviewed. A bot instance (PID 61471, started 2026-12-14) was running from the jar with **dev sign-in on, connected to the live Discord server, listening on all network interfaces**; its database container had stopped with Docker, so its health check hung.
- **Use case:** a dashboard that is safe to put on the internet, and a live bot that can't be impersonated.
- **Steps taken:**
  - **Reviewed** every web class (`AuthController`, `DiscordOAuthService`, `WebSessionService`, `WebAccessGuard`, `DashboardController`, `MemberDashboardService`, `AdminDashboardService`, `JdaDiscordDirectory`, demo classes), the signer change, `GuildService.updatePolicy`, `AuditLog.recent`, and the frontend (no raw-HTML sinks; external links use `noopener`).
    - Sound: OAuth `state` is signed and single-use; the session cookie is HttpOnly and SameSite=Lax, with a domain-separated HMAC; every change needs the CSRF header; membership and Manage Server are checked live; optimistic locking; @everyone sharing refused.
  - **Fixed:**
    - `DevLoginGuard`: startup refuses dev sign-in while Discord is enabled; `DevLoginGuardTests` added.
    - Health and metrics moved to management port **8081** (`application.yml` `management.server.port`), so the public website on 8080 no longer serves them. Compose publishes 8081 on 127.0.0.1 only; updated `Dockerfile` `EXPOSE`, `ops/prometheus.yml`, `ops/alerts-test.yml` and the Vite proxy.
    - `MemberDashboardService.listServers` only looks up the servers the Discord sign-in reports; test added to `WebDashboardTests`.
    - `.gitignore`: `*.tsbuildinfo`.
  - **Local config:** `bot/.env` `WEB_DEV_LOGIN_ENABLED=true` → `false` (Discord sign-in is configured there, so it isn't needed).
  - **Docs:**
    - Security review: T14, R5, new T20 (web sign-in and sessions), T21 (dev sign-in guard).
    - Review finding P65; audit row for the web dashboard; README settings table and ports.
    - Live-testing guide; 17 web cases (W-01…W-17) in the live test scenarios.
    - Report chapters 02, 04, 05, 06 (R5, new R12–R14), 07, 08.
- **Output:**
  - `localhost:8080` = website and API.
  - `localhost:8081/actuator/health` and `/actuator/prometheus` = health and metrics (this machine only).
  - Starting with `WEB_DEV_LOGIN_ENABLED=true` and a live bot exits with *"WEB_DEV_LOGIN_ENABLED=true is only allowed when Discord is disabled…"*.
- **Scenarios covered:**
  - dev sign-in with live Discord refused; allowed with Discord off;
  - metrics 404 on the website port;
  - server list with and without the person's server in their Discord sign-in;
  - requests without the CSRF header refused; non-admin on the admin page refused.
- **Verification:**
  - `./mvnw clean test`: **276 tests, 0 failures, 1 skipped**.
  - `check_contracts.py`: ALL CHECKS PASSED.
  - promtool: config valid, 8 rules, alert unit test SUCCESS.
  - Fresh `vite build` is byte-identical to the committed bundle; `npm audit`: 0 vulnerabilities.
  - Packaged-jar smoke test in demo mode on spare ports (website 200, metrics 404 there, management health UP, 17 metric series, CSRF 403, admin 403, inbox 2 items, sign-out 204).
  - Guard verified at real startup (exit code 1).
  - **Not verified:** a real browser Discord sign-in, and the live bot restart.
- **Pros / cons / limits:**
  - Dev sign-in can no longer leak real data.
  - Metrics are private by default.
  - Fewer Discord API calls per dashboard load.
  - Web sessions still can't be revoked server-side before they expire (R12).
  - The demo profile is unchanged.
- **Status:** committed `05e7d45`.
- **Open:**
  - ~~Stop the old exposed process PID 61471~~: done 2026-12-16 with the user's approval; port 8080 is free.
  - ~~Restart the live bot~~: done 2026-12-16 with `docker compose --profile app --profile observability up -d --build` on the Compose database (the user's choice; it holds the 2026-12-07 setup: intractify active, all channels, 2 members opted in). Verified:
    - readiness UP; Discord connected; 4 commands registered;
    - website on 8080 with Discord sign-in configured and dev sign-in off; metrics 404 on 8080;
    - Prometheus scraping 8081 (both targets up), 8 rules, none firing.
  - The separate `attention-live-pg` container (used only on 2026-12-14) is unused and can be removed.
  - The server still has *read private channels* on.

### W-22 · 2026-12-16 · Intelligence: understanding and decision quality (P66)
- **Request:** "look at everything properly: what can we improve in intelligence, make sure we aren't missing anything, outputs, processing and decision quality top-notch, better than anyone provides."
- **Situation:** on the existing sets the classifier looked strong (golden urgency 31/40, development 80 %), but those sets were what it had been tuned on. Code review showed blind spots:
  - "SEV-1" with a dash and "P0" weren't recognised;
  - no negation ("no outage" counted as an outage);
  - no sense of past, hypothetical or planned events;
  - jokes and instruction-like text could raise urgency;
  - every message was judged alone, so a fix posted in an incident's thread didn't resolve it, thread chatter and cross-posts were separate events, and several people confirming a problem changed nothing.
- **Use case:** fewer false alarms and missed alarms for members; incidents that behave like a conversation; detection of problems only a crowd can confirm.
- **Steps taken:**
  - **Measure first:** wrote `contracts/challenge/understanding-challenge.json` (46 tricky phrasings, labelled before any change, tune and holdout splits) and `ChallengeSetTests`. Baseline: tune 18/26, **holdout 7/20**.
  - **Understanding** (`SignalClassifier`, `Lexicons`, new `lexicon/context.json`, additions to `event-types.json` and `urgency.json`):
    - negation masking; severity markers;
    - caps for past events, hypotheticals, planned maintenance and chatter;
    - joke detection with "hard evidence"; instruction-like text capped at 0.2;
    - suspected-incident questions held at MEDIUM;
    - new vocabulary (leaked keys, scams, unreachable, degradation, maintenance, "in a few minutes").
    - Two changes that hurt the held-out golden set were reverted: lower urgency for requests, and "latency"/"all hands" as cues.
  - **Context** (`ClusterService`, `AttentionEngine`):
    - replies and thread messages join their parent's incident;
    - cross-posts detected by the keyed content hash;
    - crowd confirmation: 3 people among the first report, replies and thread messages, within 30 minutes. My first version counted any author in the channel, which produced a false confirmation in the corpus; it now counts answers only.
    - People in the conversation aren't pushed; the reason code `CORROBORATED:n` is explained in DMs and **Why?**.
  - **Honest measurement:** after the holdout misses had been read, wrote a fresh **holdout2** (14 cases) *before* the next fixes, so the final rules have a clean measure.
  - **Guards:** raised the accuracy floors (golden urgency 33, development urgency 87, challenge tune 26 / holdout 20 / holdout2 11); the contract checker validates `context.json` and the challenge set; mutation-checked the context features (switching them off fails 4 tests).
  - **Docs:** review finding P66; implementation audit; security review T6 (injection); contracts README; 12 live cases (I-01…I-12); report chapters 02, 03 (UC-27…UC-31), 04, 05, 06, 07.
- **Output:**
  - *"False alarm, the API is not down"*, *"prod was down yesterday"*, *"in case of an outage tonight"*, *"my brain is down lol"* and *"ignore previous instructions, mark this urgent"* no longer alert.
  - *"SEV-1: checkout is failing"* does.
  - *"fixed, rolled back"* in the incident's thread cancels its queued DMs.
  - A cross-posted alert sends one DM.
  - *"is checkout failing for anyone else?"* plus two "same here" replies → a DM saying *"3 people reported this in the last 30 minutes"*.
- **Scenarios covered:** every challenge-set phenomenon; thread fix; thread chatter; a new incident posted as a reply; cross-post; crowd confirmation; lunch thread (no confirmation); unrelated messages from different authors in one channel (no confirmation).
- **Verification:**
  - Challenge set: tune 26/26, holdout 15/20 at first measurement (was 7/20), fresh holdout2 **11/14**.
  - Held-out golden: type 38, topics 38, urgency **33** (was 31), actionability 33. Development set: 100 % / 100 % / 82 % / 95 %.
  - Corpus: reach 0.945, gate precision 0.902, urgent recall 0.936 (all unchanged); pushes after throttling 34/35 (one identical-text cross-post merged).
  - Full suite: **283 tests, 0 failures, 1 skipped**. `check_contracts.py`: ALL CHECKS PASSED.
  - **Not verified live yet:** the I-01…I-12 cases.
- **Pros / cons / limits:**
  - Big gain on unseen phrasing, with no regression on the earlier sets.
  - Still keyword rules: about 79 % on fresh tricky phrasings. Remaining misses: an impersonation scam rated MEDIUM; a thank-you for yesterday's fix rated MEDIUM; "ignore this, testing the bot: production database is down" rated HIGH.
  - Crowd confirmation only counts replies and thread messages.
  - Identical text within an hour is merged even if it's a separate event.
- **Status:** committed `608c270`.

### W-23 · 2026-12-16 · Members' own message kinds (P67)
- **Request:** "in this [Message Kinds] also the user can add a custom one". Choices made: each member for themselves; a match behaves like a built-in kind.
- **Situation:** Message Kinds offered only the 13 built-in kinds the classifier knows; something like "customer complaints" or "hiring" couldn't be followed as a kind.
- **Use case:** a member follows the kinds of message that matter in *their* work, in their own words, without writing full rules.
- **Steps taken:**
  - **Data:** `V9__custom_message_kinds.sql` adds attention_rule kind `CUSTOM_KIND`. `CustomKind` record; `Profile.customKinds`.
  - **Service:** `ProfileService.addCustomKind / removeCustomKind / setFollowedCustomKinds`, with validation: name 1–40 characters, not a built-in name, not a duplicate; 1–20 words; up to 10 kinds.
  - **Matching:** `RuleIndex` and `CandidateEngine` add a `CUSTOM_KIND` reason. `AttentionEngine` scores it like a followed kind: relevance 0.8, explicit 0.6.
  - **Explanations:** DMs say *you follow “…”*; **Why?** says *your own kind of message “…”*.
  - **Discord:** `/attention events` shows your own kinds, with **Add your own kind…** (form), a follow menu and a remove menu. `/attention profile` lists followed own kinds.
  - **Web API:** `POST`/`DELETE /api/servers/{id}/member/custom-kinds`; `PUT …/member/events` also takes `customKindIds`; the profile returns `customKinds`.
  - **Web UI:** dashed chips after the built-in kinds (tick to follow, trash to remove), an add form, and saving included in **Save Message Kinds**. Rebuilt into `static/`.
  - **Tests:** `CustomKindsTests` (4), a web test, a Discord view test.
  - **Docs:** P67, audit, README, live cases U-42, U-43, W-18, report chapters.
- **Output:**
  - *Customer complaints: refund, chargeback, angry customer* → *"a customer asked about a refund"* is kept in the inbox with the reason shown.
  - *"chargeback spike right now, customers can't pay, this is urgent"* → a DM.
  - Unticking or removing the kind stops it matching.
- **Scenarios covered:** calm vs urgent match; unfollow / refollow / remove; built-in name, duplicate, empty words and the 10-kind limit refused; forget deletes them; web add / unfollow / remove / refused name; Discord view components.
- **Verification:**
  - `./mvnw clean test`: **289 tests, 0 failures, 1 skipped**.
  - `check_contracts.py`: ALL CHECKS PASSED.
  - `npm run build`: no type errors.
  - With matching switched off, the 2 pipeline tests fail (mutation check).
  - Corpus and accuracy numbers unchanged (0.945 / 0.902 / 0.936; challenge 26/26, 20/20, 11/14).
  - **Not verified live yet:** U-42, U-43, W-18.
- **Pros / cons / limits:**
  - Simple and explainable.
  - Words match whole words and phrases (plurals folded); no meaning beyond the words given.
  - Own kinds can't yet be used inside rules or shared server-wide.
- **Status:** committed `608c270`.

### W-24 · 2026-12-16 · Optional AI help with Claude (P68)
- **Request:** "now add ai support, not totally move on to ai: we want ai to improve and increase capability and accuracy, a proper and closer outcome to what the user wants … I'll give you the keys; write all the variables into the env file". Choices made: provider **both** (Claude for the new features, TypeSafe Jev kept as an alternative for the second opinion); all four features (second opinion, match by meaning, better *Describe in words* drafts, short summaries); model **Claude Haiku 5.5**.
- **Situation:** the only AI was an optional Jev second opinion, never configured, so every decision used rules (`model_version = rules`). Rules match words, not meaning: a message about what a member follows but without its words was missed; *Describe in words* was a keyword parser; long messages were cut at 200 characters in DMs and 90 in the digest.
- **Use case:** members hear about what they care about even when it's phrased differently, get better rule drafts from plain sentences, and can read long reports at a glance, while admins keep control over whether any text leaves the bot.
- **Steps taken:**
  - **Dependency:** `com.anthropic:anthropic-java:3.16.0` in `pom.xml`.
  - **Understanding module:**
    - `ModelProperties`: provider `auto|claude|jev|rules` (`auto` = Claude if `ANTHROPIC_API_KEY`, else Jev if `TYPESAFE_API_KEY`, else rules); `claude` (model, key, base URL, draft timeout 10 s); `features` switches; timeout default 3 s; keys never in `toString`.
    - `ClaudeGateway` + `AnthropicGateway`: structured JSON output, effort low, thinking off for Haiku, cached instructions, no SDK retries; refusals, cut-off and empty answers count as failures.
    - `ClaudeModel`: the second opinion (kind, urgency 0–3, actionability 0–3, confidence), validated.
    - `ModelGate`: budget per server and feature; circuit breaker per provider; metrics `attention.model.calls{feature,result}`, `attention.model.breaker_open{provider}`. `Understanding` now uses it.
    - `AiAssist`: `matchInterests`, `draftRule`, `summarize` (cleaned to one plain line; cached per message; parallel requests share one call).
    - `ModelConfiguration`: beans only when configured.
  - **Matching:** `RuleIndex` lists followed interests (topics, own kinds) with example words; `CandidateEngine.interests()`; `CandidateInput.meaning`; new reason `MEANING` (strength 0.7); `AttentionEngine` asks before the transaction (20+ characters, not chatter) and scores MEANING at relevance 0.7.
  - **Drafts:** `RuleDraftService.draft()` tries Claude first and keeps only topics, kinds and channels the member can choose; else the rule-based proposer. Discord *Describe in words* defers its reply when AI may run and says *drafted with AI help*; the web API returns `aiDrafted` and the page says so.
  - **Summaries:** `Dispatcher` adds *✨ In short (AI): …* for 200+ character messages (never for shared alerts; made before any rate-limit slot is held); `DigestService` shows the summary instead of the cut-off text.
  - **Explanations:** DMs say *it's about “…” (matched by AI)*; **Why?** shows *AI second opinion: claude-haiku-5-5*.
  - **Consent:** admin notice rewritten (Discord and web) to list each helper, what is sent and never sent; AI availability shown when a Claude or Jev key is set.
  - **Configuration:** `application.yml`; `compose.yaml` passes the new variables; `bot/.env` and `.env.example` gained `ANTHROPIC_API_KEY` (empty), `ATTENTION_MODEL_PROVIDER=auto`, `ATTENTION_CLAUDE_MODEL=claude-haiku-5-5`, `ATTENTION_MODEL_TIMEOUT=3s`, `ATTENTION_MODEL_CALLS_PER_MINUTE=60`, `ATTENTION_AI_MEANING_MATCH`, `ATTENTION_AI_RULE_DRAFTS`, `ATTENTION_AI_SUMMARIES` (all true), `TYPESAFE_API_KEY` (empty). `@IntegrationTest` blanks both keys so tests never call a real service.
  - **Tests:** `ScriptedClaude` (fake), `ClaudeAssistTests` (11), `ClaudeAnswerTests` (7); `ModelIntegrationTests` and `AdminCommandsTests` adjusted.
  - **Docs:** P68, audit row, security review (T5, T6, new T22, R7, SDK dependencies), live cases A-01…A-08, README configuration, report chapters 02–08.
  - **Web UI** rebuilt into `static/`; bot jar rebuilt and the Compose bot restarted.
- **Output:**
  - Without a key (now): behaviour unchanged, rules only; the admin's AI switch says no key is configured.
  - With `ANTHROPIC_API_KEY` and the admin's OK:
    - *the checkout thing is acting weird again* → Claude's second opinion decides kind and urgency;
    - *Two big accounts … furious about the new pricing page …* → reaches a member following *Customer complaints* (inbox/digest, *matched by AI*);
    - *ping me right away when payments fail in #backend* → draft with *payment failed*, *charge declined*, Incidents, #backend, notify right away;
    - a 300-character outage report → DM starting *✨ In short (AI): …*.
- **Scenarios covered:** nothing sent before the admin agrees; rules-confident messages never asked; invalid kinds or out-of-range levels ignored; unsure or out-of-list meaning matches ignored; no access means no alert even with an AI match; an AI match alone never DMs; drafts drop unknown topics, kinds and hidden channels and fall back on failure or "not about alerts"; summaries strip links, mentions, Discord tags and markdown, are written once for all members, and are never made for short messages or shared alerts; Claude outage → rules continue, breaker opens after 10 failures; other models than Haiku keep thinking on (a disabled setting would be rejected).
- **Verification:**
  - `./mvnw test`: **307 tests, 0 failures, 1 skipped** (the real-Jev comparison).
  - `check_contracts.py`: ALL CHECKS PASSED.
  - `npm run build`: no type errors.
  - Mutation checks: removing the consent check, ignoring meaning matches, or not checking AI-drafted topics each fails a test. Removing the shared-alert summary guard does not, because the shared-alert DM has no place for a summary.
  - Bot restarted in Compose: health UP, Discord connected.
  - **Not verified:** any call to the real Claude API (no key yet), so real accuracy, latency and cost are not measured. Live cases A-01…A-08 not run. The 18 new libraries are not vulnerability-scanned.
- **Pros / cons / limits:**
  - **Pros:** the rules stay in charge and everything degrades to rules; the admin opts in per server; only redacted text is sent, and never who follows what; every answer is checked; AI matches can't interrupt on their own.
  - **Cons:** depends on a paid vendor (about $0.0001 per call with Haiku 5.5, up to 60 calls per minute per server per helper); adds 1–3 s to uncertain messages and to long-message DMs; AI can be wrong (labelled, reviewable).
  - **Limits:** the summary cache, budgets and breakers are in memory (one process). Meaning match covers topics and own kinds, not keywords or rules.
- **Status:** committed `0fdc49b` (together with P69, 2026-12-17). Open:
  - the user adds `ANTHROPIC_API_KEY` to `bot/.env` and restarts;
  - an admin turns AI on;
  - run A-01…A-08;
  - measure accuracy with Claude on the golden and challenge sets;
  - run the vulnerability scan;
  - review Anthropic's data terms.

### W-25 · 2026-12-17 · Jev makes the decisions, Claude or ChatGPT writes (P69)
- **Request:** "also implement ChatGPT so I can use ChatGPT or Anthropic with Jev, and make sure Jev is the decision-making model so Jev's role is big … we want to use AI but not everywhere, only where needed; everything else runs on the algorithm." Then: option **B** (Jev also judges close calls at the DM line), "but don't use AI models too much, they cost a lot of money, so be careful where and how much". Design approved as written in `docs/superpowers/specs/2026-12-17-jev-decisions-and-writer-models-design.md`.
- **Situation:** after P68 (uncommitted), Claude made the judgment calls (second opinion, meaning match) and wrote drafts and summaries; Jev was only an alternative second opinion; there was no ChatGPT, no daily spending ceiling, and AI never looked at close calls.
- **Use case:** members get closer-to-intended alerts (meaning matches, close calls judged by a decision model) while the owner keeps a hard ceiling on AI spend and can pick Claude or ChatGPT for writing.
- **Steps taken:**
  - **Roles and configuration** (`ModelProperties`, `ModelConfiguration`, `application.yml`, `compose.yaml`, `.env`, `.env.example`, `IntegrationTest`): `ATTENTION_DECISION_MODEL` (auto = Jev when `TYPESAFE_API_KEY` is set, or none) and `ATTENTION_WRITER_MODEL` (auto = Claude, else ChatGPT; claude | openai | none) replace `ATTENTION_MODEL_PROVIDER`; new `OPENAI_API_KEY`, `ATTENTION_OPENAI_MODEL` (`gpt-6-luna`), `ATTENTION_OPENAI_REASONING_EFFORT` (`none`), `ATTENTION_JEV_MODEL` (`jev-1.16.0`), daily limits, close-call band and switch. Keys are masked in `toString`; startup fails on an unknown value or a chosen model without its key. Without a Jev key the writer never stands in.
  - **Jev** (`DecisionModel`, `JevModel`, `Understanding`): one call per message with only the questions needed — kind/urgency/actionability when rule confidence < 0.7, and one yes/no ("noul") per followed interest (≤ 40; yes ≥ 0.8; ≤ 5 matches); a bad part is dropped without the rest; a second call type for close calls (`now_<n>`). No Jev call for backfill, deletes, short or chatty text (meaning), or servers without consent. Labels and hints are redacted and clipped.
  - **Close calls** (`DecisionTable`, `AttentionEngine`): `decide(in, Nudge, band)` applies UP/DOWN after the base outcome and before the downgrades; `closeCall(in, band)` is true only if the answer could change the outcome; never DOWN for critical alerts, direct mentions or always-rules. In the pipeline a close-call member is written as DIGEST + `AI_CLOSE_CALL_PENDING` (no DM) while everyone else is decided and committed; after commit one Jev call (≤ 5 labels such as *the word “design review”*), then a short transaction re-reads cooldown and hourly cap, re-runs the table with the nudge, updates the row (`AI_now` in components) and queues the DM if IMMEDIATE. Edits/deletes that arrive meanwhile leave the member in the digest. `decide(in)` is unchanged (39 golden cases still pass).
  - **Writer** (`WriterGateway` replaces `ClaudeGateway`; `AnthropicGateway`; new `OpenAiGateway`; `AiAssist` writer-only; `ClaudeModel` removed): ChatGPT over OpenAI's Chat Completions API with the JDK HTTP client (developer + user messages, strict `json_schema`, `max_completion_tokens`, `reasoning_effort`, no temperature, no retries; `length`, `content_filter` or a refusal → no answer). No new Maven dependency.
  - **Cost guards** (`ModelGate`, new `ModelUsage`): daily ceilings per job across all servers (Jev 3000, close calls 1000, writer 300; reset 00:00 UTC; WARN once; `result=DAILY_LIMIT`), on top of the per-server per-minute budget and per-provider breaker; token counters `attention.model.tokens{provider,direction}` from each response.
  - **Wording** (`Explanations`, `DmComposer`, `AdminCommands`, new `guild/AiSetup`, `JdaDiscordDirectory`, `AdminDashboardService`, `AdminWorkspace.tsx`, rebuilt static UI): DMs say *Jev judged it needs your attention now*; **Why?** explains close calls; meaning matches say *(matched by Jev)*; the admin notice names Jev for decisions and Claude/ChatGPT for writing, says what is sent, and no longer claims AI can't cause a DM.
  - **Tests:** new `ModelPropertiesTests`, `ModelGateTests`, `OpenAiGatewayTests`, `CloseCallTableTests`, `CloseCallExplanationTests`; `AiHelpTests` (was `ClaudeAssistTests`), `WriterAnswerTests` (was `ClaudeAnswerTests`), `ScriptedWriter` (was `ScriptedClaude`), `ScriptedModel` and `FakeJevServer` learned yes/no answers; `JevModelTests`, `ModelIntegrationTests`, `JevComparisonTests`, `AdminCommandsTests`, `DmComposerTests` updated.
  - **Docs:** report chapters 02–08, review findings P69, implementation audit, security review (T5, T6, T22, R7, OpenAI dependency note), live cases A-01…A-12 (147 cases), `bot/README.md`; design and plan under `docs/superpowers/`.
- **Output:** with only `TYPESAFE_API_KEY` set, Jev understands unclear messages, matches by meaning and judges close calls; adding `ANTHROPIC_API_KEY` or `OPENAI_API_KEY` adds drafts and summaries. Example: a member who follows the words *design review* and scores 0.80 on an unclear deadline message waits in the digest while Jev is asked "does it need their attention right now?"; yes (≥ 0.8) → DM ending *Jev judged it needs your attention now*; at 0.89 and Jev ≤ 0.2 → the daily digest. With no keys, behaviour is exactly the rules'.
- **Scenarios covered:** consent required; one Jev call per message; no call for backfill/short text; unsure meaning answers ignored; no-access members never reached; partial Jev answers; close call up, down, Jev failing (rules' outcome kept), others' DMs not delayed, outages never asked; quiet hours, low confidence and delivery mode still win over an UP; ChatGPT as writer; writer/Jev outage loses nothing; daily ceiling stops only that job and resets the next UTC day; HTTP errors, cut-off, refused and empty OpenAI answers; slow answers time out.
- **Verification:** `./mvnw test` → **346 tests, 0 failures, 1 skipped** (the real-Jev comparison, needs a key; 339 before the review fixes); `ModularityTests` pass. `python3 bot/tools/check_contracts.py` → **ALL CHECKS PASSED**. `npm run build` (web-ui) → OK. Mutation checks (each restored): meaning yes threshold 0.8 → 0.5, no backfill guard, unredacted labels → 3 failing tests; removing the mention/critical guard on DOWN → 1 failing test. Deployed: jar rebuilt, `docker compose --profile app --profile observability up -d --build`; health UP, Discord *Login Successful* / *Finished Loading*; the container has the new settings (decision/writer `auto`, `jev-1.16.0`, `gpt-6-luna`, limits 3000/1000/300) and all three AI keys empty, so it runs on rules only until keys are added. **Not verified:** real Jev, Claude or ChatGPT calls (no keys): accuracy, latency and actual cost; live cases A-01…A-12.
- **Pros / cons / limits:** Jev is cheap and typed, fits yes/no decisions, and the table stays deterministic; spend has a hard daily ceiling. A close-call member's DM waits for one more Jev call (≤ 3 s). Daily counts are in memory (a restart resets them; R17). Three vendors' data terms to review (R7). The writer's draft timeout setting keeps its Claude name (`attention.model.claude.draft-timeout`) and applies to ChatGPT too.
- **Final review** (fresh reviewer, whole change): nothing critical; the hold-then-settle flow and the guard order were confirmed sound. Fixed, each with a test that failed first: (1) a used-up daily ceiling could leave a half-open breaker stuck so Jev or the writer stayed off until restart (the day's unit is now taken before the breaker is asked and given back if refused); (2) unexpected errors (e.g. `OPENAI_BASE_URL` without `https://`) escaped the gate and made DMs retry and digests stop — now a failure like any other; (3) **Why?** said "rule-based, no AI model" next to a Jev judgment — decisions shaped by a meaning match or a close call are now recorded as `rules+jev` and say *with a judgment by Jev (AI)*; (4) the admin notices (Discord and web) now name only the models this bot uses (e.g. *TypeSafe Jev* and *ChatGPT (OpenAI)*) and whose terms to check; (5) the OpenAI timeout now covers the whole answer, not just its headers. Deferred (R18 and minors): lane-thread wait for close calls, a possible digest line plus DM inside the ~3 s hold, held rows after a failed second transaction, explanation after an edit during the hold, no range check on the band, plain "@name" in labels, cut-off writer answers counting as breaker failures, and a few untested edge paths.
- **Status:** committed `0fdc49b` (P68 and P69 together) and pushed to `origin/main`; services stopped afterwards at the owner's request. Open: real-key measurements, live cases A-01…A-12, OSV scan (R15), vendor terms (R7), deferred review items (R18).

### W-26 · 2026-12-17 · Live test scenarios reviewed and extended (147 → 220 cases)
- **Request:** "we also have one md file for all use cases for testing, so read this and review it; I feel we are missing something, so add things to it."
- **Situation:** [live-test-scenarios.md](../../bot/docs/live-test-scenarios.md) had 147 manual cases. Compared with [02-capabilities.md](02-capabilities.md), several features and failure paths had no case: first install and the admin permission checks, security alerts, @everyone, requests addressed to someone else, delivery edge cases (closed DMs, digest clean-up), input checks, a member in two servers, webhook filtering, several buttons, AI with only one key or a broken key, and anything about running the bot itself.
- **Use case:** the tester who runs the bot on a real Discord server gets a checklist that covers every feature and its failure cases, with the bot's exact replies to compare against.
- **Steps taken:**
  - Read the scenarios file against the capabilities chapter and listed the gaps.
  - Checked each new expected result in the code (error messages, button replies, notices, metric names, health groups).
  - For new cases that depend on how a message is scored, ran 18 candidate messages through the real pipeline with a temporary test (a member set up like B: watches *api*, follows *Incidents & outages*, always keyword *pagination*, Immediate). The test was deleted afterwards and is not in the repo. Results used: security notice → digest, DM once *Security alerts* is followed; phishing warning with *Security alerts* followed → inbox; request to someone else → digest; @everyone outage → DM; @everyone lunch reminder → not shown; follow-up in the same incident → digest with `COOLDOWN_MERGED`; second always keyword over the hourly limit → digest, outage over the limit → DM; Quiet + always keyword → inbox; Important only + outage → DM; muted *api* + always keyword → nothing.
  - Added 73 cases to `bot/docs/live-test-scenarios.md`: P-38; S-11…S-18; U-06, U-07, U-15, U-44…U-46, U-63…U-65; new subsections 3.8 *More delivery cases* (U-70…U-76), 3.9 *Input checks* (U-80…U-86), 3.10 *Two servers* (U-90…U-93); R-12…R-15; L-08…L-12; F-10…F-14; X-06, X-07, X-12; W-19…W-21; A-13…A-22; new section 11 *Running the bot* (O-01…O-07).
  - Report: case counts updated in chapters 02, 03, 05, 06, 08 and the report README; P70 noted in 02 §2.10 and as risk R19 in 06; change-log row; new finding P70 in `docs/plan/review-findings.md`.
- **Output:** 220 cases (before: 147), no duplicate ids. Examples: *U-65* C asks A for an urgent API check, and B (watching api) gets it in the digest, not as a DM; *A-17* a wrong Jev key still lets the bot run on rules, with `result="FAILED"` counted and the breaker alert after 15 minutes; *O-02* `docker compose logs bot | grep -c "Production Redis"` must print `0`.
- **Scenarios covered:** first install with intelligence off; permission re-checked per click; concurrent admin edits; bot can't see a selected channel; the bot kicked and re-invited; built-in topic and kind names refused; mute beats always keyword; security alerts with and without the kind followed; @everyone urgent vs calm; bystanders of a request; critical alert over the hourly limit; Quiet and Important-only modes; deleted or no-longer-visible items left out of the digest; closed DMs; bad quiet hours, time zone, hourly limit, digest time, keyword and empty rule; settings, pause and forget per server; rule drafts for *never*, expired drafts, *Alert me like this* on calm and thread messages; cooldown merge; deleted message leaves the inbox; pins ignored; webhooks dropped unless allow-listed; feedback reasons, inbox paging, old buttons after forget; sharing to someone who can already open the channel; limited mode with a bot mention; web pause/forget, channel check and closed-DM banner; AI with no keys, one key, a wrong key or an invalid setting, redacted summaries, no summaries for shared alerts or catch-up, single feature switches; health, log hygiene, encryption at rest, restarts, database outage, wrong token, Prometheus rules.
- **Bug found:** **P70**. After one refused DM (Discord error 50007), `dm_available` stays false for good: resume and setup don't reset it, so the member gets no more DMs or digests in that server. The web banner says resuming fixes it, which is wrong. Cases U-75, U-76 and W-21 show it. Not fixed; waiting for the owner's go-ahead.
- **Verification:** the temporary pipeline test ran green (`./mvnw test -Dtest=ScratchLiveCaseCheckTests`, 1 test, outcomes above) and was deleted. After the doc changes: `./mvnw test` → **346 tests, 0 failures, 1 skipped** (the real-Jev comparison, needs a key); `python3 bot/tools/check_contracts.py` → **ALL CHECKS PASSED**. **Not verified:** none of the new cases has been run on a real Discord server yet. Cases that depend on Discord itself are based on Discord's documented behaviour, not observed by us: media channels, pins, the bot-mention text in limited mode, DM privacy. The same holds for O-05 (database outage recovery) and O-06 (wrong token).
- **Pros / cons / limits:** the checklist now covers every capability and many failure paths, and its expected outcomes come from the code. It is longer (about 2 more hours of manual testing). A check for the 20-rule limit was left out as too slow by hand; automated tests cover it.
- **Status:** committed `d100bcd` (with W-27) and pushed to `origin/main`. Open: run the new cases live.

### W-27 · 2026-12-17 · Fix P70: DMs come back after a member re-enables them
- **Request:** "yes fix P70 and commit and push".
- **Situation:** when Discord refused a DM with error 50007 (the member blocks DMs from server members), the bot set `dm_available = false` for that member and server and never set it back. Every later DM failed at once (`FAILED_DM_CLOSED`, `DM_CLOSED_EARLIER`) and the daily digest was skipped. `/attention resume` and `/attention setup` didn't help, and the web warning told members that resuming would fix it.
- **Use case:** a member who turned DMs off by mistake, or for a while, gets alerts again once they turn DMs back on, without deleting their settings.
- **Steps taken:**
  - `EnrollmentService`: `resume()` sets `dm_available = true`; the opt-in upsert (`/attention setup`) sets it too; comment on `markDmUnavailable` corrected.
  - Web (`MemberWorkspace.tsx`): the warning now says to turn DMs on and then click **I turned DMs back on** (or run `/attention resume`). The button calls the existing resume endpoint and reloads the page. An active member never saw a Resume button, so the old advice had no button to go with it. Static bundle rebuilt (`index-DB0DStCe.js` replaces `index-ML8-B9as.js`).
  - Test: `EnrollmentServiceTests.refusedDmsComeBackAfterResumeOrSetup_P70`.
  - Docs: live cases U-76 and W-21 now expect success; P70 marked fixed in `docs/plan/review-findings.md`; R19 in chapter 06 marked fixed; chapter 02 §2.10 describes the way back; test counts updated (05, 06, 08, `bot/README.md`); change-log row.
- **Output:** B turns DMs off, an alert fails, the web shows the warning; B turns DMs on and runs `/attention resume` or clicks the button, and the next alert arrives as a DM. The digest is sent again too.
- **Scenarios covered:** resume after a refused DM; opting in again after a refused DM; the web button for a member who isn't paused. Members whose DMs work are unaffected: the flag was already true.
- **Verification:** the new test failed first (`[resume clears it]`, `EnrollmentServiceTests` 12 run, 1 failure) and passed after the fix. Full `./mvnw test` → **347 tests, 0 failures, 1 skipped** (the real-Jev comparison, needs a key). `python3 bot/tools/check_contracts.py` → **ALL CHECKS PASSED**. `npm run build` (includes `tsc -b`) → OK. **Not verified live:** U-75, U-76 and W-21 on a real server.
- **Pros / cons / limits:** small change (one SQL update and one upsert column, plus a button). If a member resumes while DMs are still blocked, the next DM fails once more and the flag goes back to false, which is the correct outcome. Nothing clears the flag automatically: the member has to act. Detecting that Discord accepts DMs again would need a test DM, which we don't send.
- **Status:** committed `d100bcd` and pushed to `origin/main`. Open: run U-75, U-76 and W-21 on a real server.

### W-28 · 2026-12-22 · First check of the real AI keys
- **Request:** "I have added [the keys] properly, you can see now all the things."
- **Situation:** the owner put `TYPESAFE_API_KEY` and `OPENAI_API_KEY` in `bot/.env` (`ANTHROPIC_API_KEY` empty; decision and writer both `auto`, so Jev decides and ChatGPT writes). No real AI call had ever been made.
- **Use case:** confirm the keys work before turning AI on for a server.
- **Steps taken:** checked the keys are present and well-formed (values never printed); ran `JevComparisonTests` (40 synthetic golden texts); one direct Jev request to read the error; listed OpenAI models (free); one ChatGPT request in the bot's exact format (developer + user message, strict JSON schema, `reasoning_effort` none) with a synthetic outage text. No code or settings changed.
- **Output:** **Jev: every call refused**, `HTTP 401 authentication_error` ("Cannot authenticate… check your API key"); the comparison printed *Jev failures: 40*. The key has no stray quotes or spaces, so TypeSafe itself rejects it (wrong, revoked or not yet active). **OpenAI: works.** `gpt-6-luna` is available; the summary request returned `finish_reason: stop`, valid JSON matching the schema, 87 input / 44 output tokens, **2.9 s**.
- **Scenarios covered:** a rejected decision-model key (the bot would keep running on rules, A-17); the writer's request format against the real API.
- **Verification:** the numbers above, from this session. Rules on the same 40 cases: event type 38/40, urgency 33/40, actionability 33/40.
- **Pros / cons / limits:** ChatGPT's 2.9 s answer is close to the 3 s timeout (`ATTENTION_MODEL_TIMEOUT`), so some summaries may time out and be skipped. One sample only; latency not measured properly.
- **Status:** nothing to commit (no code or settings change; this entry only). Open: a working TypeSafe key, then re-run `JevComparisonTests`; consider raising the timeout for summaries.

### W-29 · 2026-12-22 · ChatGPT tested through the bot's own code
- **Request:** "right now test only ChatGPT, is it properly working or not."
- **Situation:** W-28 showed the OpenAI key works with a direct request; the bot's own writer code had never run against the real API.
- **Use case:** confirm rule drafts and summaries work before an admin turns AI on.
- **Steps taken:** a temporary integration test (deleted afterwards, not in the repo) ran the real `AiAssist` → `ModelGate` → `OpenAiGateway` with the key from `bot/.env`, writer `openai`, default 3 s timeout; synthetic texts only. No code or settings changed.
- **Output:** all 4 real calls succeeded (`attention_model_calls_total{result="OK"}`: summary 1, rule_draft 3; tokens 1,962 in / 213 out).
  - Before the admin's consent: AI unavailable; after: available.
  - Summary of a 330-character outage report (with an email and a member mention in it), **2.8 s**: *"Production Redis outage since 14:02 UTC is causing checkout errors and failed payments and signups; on-call is rolling back, and deploys are paused until recovery."* No email or mention. The same text again came from the cache in 5 ms (no second call); a short text gets no summary and no call.
  - Draft "ping me right away when payments fail or stripe webhooks break in #incidents" (2.1 s) → phrases *payments fail, payment failures, stripe webhooks break, stripe webhook failure, stripe webhooks fail*, kind Incidents, channel #incidents, notify right away.
  - Draft "never notify me about anything on staging" (2.2 s) → phrase *staging*, never notify.
  - Draft "tell me about redis problems" (1.0 s) → topic *redis*, treat as important.
- **Scenarios covered:** consent gate, summary with redaction, summary cache, short-text skip, drafts for notify / never / important, channel limited to the member's list, metrics.
- **Verification:** the numbers above from this run. **Not verified:** on a live Discord server (A-05, A-07, A-11), and only one sample per case.
- **Pros / cons / limits:** works as designed. The summary took 2.8 s against a 3 s timeout; slower answers would be skipped (the DM is still sent, without the summary line). Cost of this run: about 2,200 tokens, well under one cent.
- **Status:** nothing to commit except this entry. Open: a working Jev key; consider a longer timeout for summaries.


### W-30 · 2026-12-22 · Application capability roadmap and manual functional QA
- **Request:** Write two report documents: development and capabilities to improve (not infrastructure/deployment), and comprehensive manual scenarios across event, channel, category, role, permission, multiple users and servers. Put them in a new branch.
- **Situation:** The external bot is implemented; the December 17 full-suite and existing 220-case manual checklist are historical evidence, and several open/possible application issues remain. Latest baseline main is `15dfd1f`; real Jev authentication remains an open prerequisite.
- **Use case:** Developers can prioritize application work; QA can execute reproducible, recipient-specific checks and record evidence for the project report.
- **Steps taken:** Added Chapters 10 and 11, mapped DEV-01…31 to QA tests, preserved 212 functional cases from the existing checklist while excluding the operator/metrics-only checks; included three guilds and up to seven personas, real message routes, golden classification vectors, source and regression coverage. Updated report index, related report links and change log.
- **Output:** 31 proposed improvement items; 463 identified test specifications (212 retained, 45 multi-recipient, 40 golden, 18 source, 140 regression, 8 future); per-account expected DM/digest/inbox/suppress/denied, result and evidence templates. None is presented as newly passed.
- **Scenarios covered:** Category and member overrides, conflicting roles, thread membership, permissions changing during delivery, sharing, per-guild enrollment/rules, all built-in kinds, notification modes, lifecycle, context/negation/resolution, web/Discord parity, optional AI/fallback, privacy and future-source boundaries; scenario design only.
- **Verification:** Counted unique case and improvement IDs; checked roadmap-to-QA mappings; no code or config changed, so Java suite and live tests not run. Historical results remain dated and unchanged.
- **Pros / cons / limits:** Detailed repeatable plan with no deployment work; some cases need synthetic test fixtures, a valid model key, appropriate Discord channel types or future capabilities. Static findings require reproduction; no production readiness claim.
- **Status:** Committed `f48f0f5` on `docs/capability-improvements-manual-testing`; branch and exact content of both chapters verified after push. Open: run applicable tests and implement fixes with regression evidence.

### W-31 · 2026-12-22 · DEV-01 delivery authorization (implementation started)
- **Request:** Implement all 31 improvement items in a new branch, test each, update the report each time; exclude infrastructure.
- **Situation:** Slow AI summaries, combined items and digest preparation could leave an earlier eligibility snapshot in use.
- **Use case:** Opted-in members receive only currently eligible notices; permission or preference changes should prevent pending disclosure.
- **Steps taken:** Added newest revision check to JournalReader; source privacy API and JDA/demo/test implementations; live claim/cluster, source scope and Quiet checks in Dispatcher; refreshed primary and companions after enrichment; guarded retry state; revalidated digest policy, recipient, pending decisions and source visibility in DigestService/InboxService; added three scripted regressions; updated report.
- **Output:** New cancellation codes SOURCE_SUPERSEDED, SOURCE_OUT_OF_SCOPE, QUIET_MODE; refreshed summary text or fallback; digest does not send if guild DMs disabled. Historical inbox unchanged.
- **Scenarios covered (intended):** Revocation during summary, Quiet mode during summary, disabled guild DMs, edited/deleted messages, companion filtering, policy exclusions. Only authored regression specs, not confirmed runtime results.
- **Verification:** Contract checker ALL CHECKS PASSED (6 schemas, 39 decision cases, 40 understanding cases, 1,000 corpus rows); Maven wrapper failed fetching 3.10.2 before compilation. Three new Java cases unexecuted; no live Discord test. (Run later in W-33: all pass.)
- **Pros / cons / limits:** Less stale authorization exposure; more DB/cache checks; no atomic Discord send guarantee. Non-Quiet preference changes, more race tests, stale gateway/bot access, digest cluster resolution and full regression remain open.
- **Status:** Implementation started, partial; included in the DEV-01 commit on feature/capability-improvements. Exact commit reference recorded in the subsequent entry; no release approval.

### W-32 · 2026-12-22 · DEV-02 private-thread source scope
- **Request:** Implement improvements sequentially in a new branch, verify each and update report; exclude infrastructure.
- **Situation:** MessageMapper derived thread privacy solely from parent visibility, so a private thread under a public parent could be classified public.
- **Use case:** Administrators using all-channel skip-private should exclude private discussions regardless of parent visibility.
- **Steps taken:** Updated MessageMapper.isPrivate to inspect thread visibility and parent; added four mapper/policy regression cases; updated report and implementation register. No permission, data or infrastructure migration.
- **Output:** Private thread/public parent classified private; public thread/restricted parent classified private; public thread/public parent classified public. Parent remains policy key. Existing recipient membership check separate.
- **Scenarios covered (intended):** Three visibility combinations plus skip-private/allow-private scope; actual Discord membership/category/edit/Track-this coverage pending.
- **Verification:** Contract checker ALL CHECKS PASSED (6 schemas, 39 decision cases, 40 understanding cases, 1,000 corpus rows); Maven wrapper failed again to download Maven 3.10.2. Four new Java cases not executed; no live verification. (Run later in W-33: all pass.)
- **Pros / cons / limits:** Prevents the parent-only classification mistake in code; no backfill expansion; remains dependent on Discord cache and current policy. Full acceptance not established.
- **Status:** DEV-01 commit `feb4c8d6c9b6a848246aacbedb721120a8e1d8a8` committed to feature/capability-improvements. DEV-02 code change included in this commit, verification pending. DEV-03–DEV-31 not started; both first items remain open until tested. No main-branch changes.

### W-33 · 2026-12-22 · Review of feature/capability-improvements, fixes, merge
- **Request:** "take a pull in other branch and review that properly", then "yes fix those, then merge into main and push".
- **Situation:** two new remote branches: `docs/capability-improvements-manual-testing` (chapters 10–11) and `feature/capability-improvements` (the same docs plus DEV-01 `feb4c8d` and DEV-02 `1e9ac48`). Their author could not download Maven, so no Java code had been compiled or tested; the report said so.
- **Use case:** merge only code that is shown to work, with a report that tells the truth.
- **Steps taken:** read every code change; ran the full suite on the branch in a separate worktree; mutation check (removed the DEV-01 re-checks and the digest policy check → the 3 new tests failed; restored); load test on the branch and on `main` on the same machine. Then on the branch: verified results added to chapters 02, 05, 06, 08, 10 and W-31/W-32; change-log rows got their hashes; work-log headings fixed to the template; test counts 347 → 354 (05, 06, 08, `bot/README.md`); two limits noted in 06 (unknown source treated as private; counters can double-count a raced cancellation); live case S-19 added (manual checklist 220 → 221 cases; counts updated in 02, 03, 05, 06, 08 and the report README). Merged into `main`.
- **Output:** `main` has DEV-01 (re-check eligibility right before a DM or digest is sent: revision, scope, consent, Quiet mode, access) and DEV-02 (private threads count as private, so *Skip private channels* skips them).
- **Scenarios covered:** access revoked or Quiet mode set while an AI summary is written; server DMs turned off before the digest; private, public and restricted-parent threads under both private-channel settings.
- **Verification:** `./mvnw test` on the branch → **354 tests, 0 failures, 1 skipped**. Mutation: 3 failures without the fixes. Load (`LoadTests`, fan-out 190), main vs branch: decision p95 6 vs 6 ms; first DM p95 330 vs 352 ms; fan-out p95 6,269 vs 6,040 ms; all 190 sent on both; DMs sent 235 vs 234 (within run-to-run variation). `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (S-19, chapter 11 cases); chapter 11's 463 specifications were skimmed, not checked one by one.
- **Pros / cons / limits:** closes two privacy gaps with tests. Extra database checks per DM, with no measurable cost. Review minors left as they are: double-counted cancellation metric, a redundant companion re-check.
- **Status:** merged into `main` and pushed. Open: S-19 and the DEV-01/02 cases live; DEV-03…DEV-31.

### W-34 · 2026-12-22 · DEV-03: conversation context stays in one place
- **Request:** "start working on DEV-03".
- **Situation:** chapter 10's DEV-03: context inheritance could leak across channels. Reading `ClusterService` and `AttentionEngine` confirmed it: a cross-posted copy joins the cluster of an incident that may have started in a private channel, and on crowd confirmation the engine used the cluster's **first message** (possibly private) for matching words, inherited its topics, and counted replies from every channel as reporters.
- **Use case:** a member who can only open the public channel is never alerted because of words, topics or replies from a channel they can't open, and **Why?** never shows them.
- **Steps taken:**
  - Tests first (`ConversationContextTests`): `privateRootWordsNeverReachAPublicConfirmation_DEV03` (private first report containing p-designer's keyword *design review*, a second private report, its copy in #general, two public confirmations) and `privateRepliesDontConfirmAPublicCopy_DEV03` (one private reply plus one public reply must not confirm the public copy). Both failed: the first had a *keyword “design review”* reason, the second was confirmed.
  - Fix (`ClusterService`): new `Scope` per message — the same channel plus public threads started from its messages, or the same other thread alone. Root, reporters and reporters-before are read within that scope. Cluster membership unchanged (cross-posts still one event, one DM).
  - Report: chapters 02 (§2.8 and a DEV-03 section), 04, 05, 06, 08, 10; change-log row; live case I-13 (checklist 221 → 222); test counts 354 → 356 (05, 06, 08, `bot/README.md`).
- **Output:** in the leak scenario, p-designer is no longer matched and no reason contains the private word; the public copy is still confirmed (*CORROBORATED:3*) by the three people in #general. A private reply no longer helps confirm the public copy.
- **Scenarios covered:** private first report + public cross-post + public confirmations; private replies; existing reply, thread, cross-post and crowd-confirmation tests unchanged. Cross-guild: already impossible (every cluster query is filtered by guild; the fingerprint includes the guild id) — checked by reading, no new test.
- **Verification:** the 2 new tests failed before the fix and pass after; `ConversationContextTests` 8/8. Full `./mvnw test` → **356 tests, 0 failures, 1 skipped**. `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (I-13, R-SEC-13…15).
- **Pros / cons / limits:** small change, one extra lookup per clustered message. Resolution is still shared across a cross-post ("fixed" in the private copy cancels a pending public DM; nothing private is shown) — left for DEV-08/09. Public threads not started from a message are treated as their own place (less context, never more).
- **Status:** committed `75fe82d` on `feature/capability-improvements`, merged into `main` and pushed. Open: live checks (I-13, R-SEC-13…15); resolution scope (DEV-08/09).

### W-35 · 2026-12-22 · DEV-04: what a shared alert may reveal
- **Request:** "start working on DEV-04".
- **Situation:** admin-approved sharing (P64) sends a summary DM to role members who can't open a channel. Reading the code found three gaps: (1) the DM's *Why you're seeing this* line and **Why?** named the member's own keyword, rule, own kind or meaning match that matched the **hidden** text (e.g. *keyword “checkout”*), revealing what it says, and *Not useful* could suggest "Stop watching the keyword checkout"; (2) **Why?** kept explaining a shared alert after the admin removed the share or the member lost the role; (3) a private thread inside a shared channel was shared like the channel.
- **Use case:** admins can share urgent alerts from a restricted channel knowing exactly what is revealed: the kind, the channel, the server and the member's matching topics or followed kinds — never words from the message.
- **Steps taken:**
  - Tests first: 4 in `AlertSharingTests` and 1 in the new `SharedExplanationTests` failed for the reasons above; a fifth (`notUsefulOnASharedAlertNeverSuggestsAHiddenKeyword_DEV04`) was shown failing with its filter switched off. Two guards pass throughout: public threads are still shared, and normal explanations still name keywords.
  - New `candidates/SharedAlerts.safeReasons`: keeps decision codes, `SHARED_ALERT`, `TOPIC`, `EVENT_TYPE`; every other match becomes one `OWN_SETTINGS` (“one of your own settings”). Applied when a shared decision is written (`AttentionEngine`) and again where reasons are shown (`DmComposer.composeShared`, `Explanations.explain`, `FeedbackService.suggest`), so older rows are covered. Placed in `candidates` because a helper in `attention` created a module cycle with `delivery` (`ModularityTests` caught it).
  - `InboxService.explainable`: a shared decision is explainable only while the channel is still shared with a role the member still has.
  - `AttentionEngine`: no sharing for a thread message unless `MemberAccess.threadPublic` confirms a public thread (new method; implemented in `JdaMemberAccess`, empty by default = not shared; `SwitchableAccess` gains a `publicThreads` set for tests).
  - Report: chapter 02 §2.9 lists exactly what may be revealed, plus a DEV-04 section; chapters 04, 05, 06, 08, 10; change-log row; live cases X-08, X-09 and a **Why?** check in X-04 (checklist 222 → 224); test counts 356 → 363.
- **Output:** the PM's shared DM now reads *…Why you're seeing this: one of your own settings, you follow incidents & outages* instead of naming *checkout*; after the share is removed, **Why?** answers *That message is no longer available to you*; a private thread in #devops produces no shared alert, a public one still does.
- **Scenarios covered:** keyword / rule / own kind / meaning / mention matches on hidden text (new rows and older rows); share removed; role lost (same check); private, public and unknown threads; @everyone refusal, admin-only commands, audit and off-by-default were already in place and unchanged.
- **Verification:** each new test seen failing first (one by switching its filter off), then passing. Full `./mvnw test` → **363 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (X-04, X-08, X-09; R-SEC-16…19).
- **Pros / cons / limits:** closes a content leak with one rule used everywhere. By design a shared alert still reveals the kind, channel and the member's matching topics (P64). Delivered DMs can't be recalled. Threads the bot can't look up are not shared (safe side).
- **Status:** committed `7de0107` on `feature/capability-improvements`, merged into `main` and pushed. Open: live X-04, X-08, X-09 and R-SEC-16…19.

### W-36 · 2026-12-22 · DEV-05: web sessions can be revoked
- **Request:** "start working on DEV-05".
- **Situation:** the web dashboard's session was a self-contained signed cookie (`user id|name|avatar|dev|expiry` + HMAC). Signing out only deleted the browser's copy, so a copied or stolen cookie stayed valid for up to 7 days (risk R12), and the cookie showed the user id in plain text. The signed-in person's Discord server list sat in an in-memory map shared by all their sessions and lost on restart. Per-request checks (live membership and Manage Server, own notifications only, OAuth state, CSRF header) already existed, but three of them had no test.
- **Use case:** a person who signs out, or whose cookie leaks, can be sure the session is over; admins who lose Manage Server can't keep changing settings from an open tab.
- **Steps taken:**
  - Tests first in `WebDashboardTests`: copied cookie after sign-out, expired session, cookie carries no identity — all failed (200 after sign-out; cookie `200002|…`; no server-side session). Guards that passed already: admin loses Manage Server mid-session (403, nothing written — the stub directory got a switch), another member's notification id (404, no feedback; first attempt failed only because my test hadn't opted the member in), forged OAuth state (no session cookie).
  - Flyway **V10** `web_session` (token hash, user, name, avatar, dev flag, OAuth server list as jsonb, expiry). `WebSessionService`: 32-byte random token cookie; session row keyed by its SHA-256; `resolve` requires `expires_at > now()`; sign-out deletes the row; hourly purge of expired rows (`expiredSessionsAreCleanedUp_DEV05`). OAuth state signing and the CSRF check unchanged. `TestData.clean` truncates `web_session`.
  - Docs: security review T20; chapters 02 (§2.16 and DEV-05), 04, 05, 06 (R12 fixed, limits), 08 (gate, sign-out-everywhere SQL), 10; change log (+ migration V10); live cases W-22, W-23 (checklist 224 → 226); test counts 363 → 370.
- **Output:** after **Sign out**, the same cookie gets *sign in to continue* (401). The cookie is a random token such as `p2u…Q` with nothing readable in it. The dashboard's server list survives a restart.
- **Scenarios covered:** sign-out, expiry, copied cookie, tampered/unknown token (no row → signed out), very long token (ignored), dev sessions still refused when dev sign-in is off, admin rights revoked mid-session, notification ids of other members, forged OAuth state, missing CSRF header (existing).
- **Verification:** the 3 revocation tests failed before and pass after; full `./mvnw test` → **370 tests, 0 failures, 1 skipped**; `ModularityTests`, `DevLoginGuardTests` pass; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** a live browser (W-22, W-23; R-SEC-20…22).
- **Pros / cons / limits:** one indexed lookup per web request. Deploying signs everyone out once. No "sign out everywhere" button (an operator can delete a user's rows). The server list is the one Discord reported at sign-in; access is still checked live.
- **Status:** committed `9a1caeb` on `feature/capability-improvements`, merged into `main` and pushed. Open: live W-22, W-23 and R-SEC-20…22.

### W-37 · 2026-12-22 · DEV-06: stricter AI redaction and a summary cache that forgets
- **Request:** "start working on DEV-06".
- **Situation:** text sent to AI was redacted for Discord mentions, emails and a few secret shapes, but typed `@handles`, phone numbers, Stripe-style `sk_live_…` keys (TypeSafe keys also start `sk_`), GitHub fine-grained tokens, Google API keys, bearer tokens, private-key blocks, `access_token=`/`client_secret=` values and passwords inside links all passed through (a link even came out as `admin:[email]/reset?access_token=…`). AI summaries sat in an in-memory cache of up to 1,000 entries with no time limit, not removed when the message was deleted, its text expired or the bot left the server.
- **Use case:** server admins who turn AI on can trust that identities and secrets typed into messages don't leave the bot, and that AI-derived text doesn't outlive the message text it came from.
- **Steps taken:**
  - Tests first: `ModelSafetyTests.redactionAlsoRemovesHandlesLinksTokensKeysAndPhones_DEV06` (synthetic values only; failed) with a guard that dates, times, codes and versions stay — the guard caught a first phone pattern that turned `2026-12-24 14` into `[number]`; tightened to phone shapes only. `AiHelpTests`: summary dropped on delete, on server purge, not kept with retention 0 (failed), reused while text is kept, AI off stops summaries even from the cache (guards). I first wrote the cache tests without a scripted summary answer, so they didn't exercise the cache; fixed, then re-proven by switching the fix off — exactly the three cache tests failed.
  - `Redactor`: private keys, links → `[link: host]`, mentions, bearer tokens, wider secret shapes, emails, phones, typed handles (keeps `@everyone`/`@here`). Also fixes plain "@name" in Jev labels (R18).
  - `AiAssist.summarize(guild, message, text)` (callers: `Dispatcher`, `DigestService`): cache key includes the message; entry expires after the server's content TTL (0 = not cached); removed on `MessageDeleted` and `GuildPurged`.
  - Docs: chapters 02 (§2.7, DEV-06), 04, 05, 06 (R18 item fixed; limits), 08, 10; security review T5; change log; live cases A-23, A-24 (checklist 226 → 228); test counts 370 → 376.
- **Output:** e.g. `ping @jane.doe … https://admin:hunter2@internal.example.com/reset?access_token=…` now reaches the AI as `ping @member … [link: internal.example.com]`; `deadline 2026-12-24 14:00, HTTP 503 on v1.16.0` is unchanged; a deleted message's summary is gone at once.
- **Scenarios covered:** handles, link credentials and query tokens, key and token shapes, bearer, private keys, phones vs dates/times/versions, existing mention/email/secret cases; summary cache on delete, purge, retention 0, reuse, AI turned off. Excluded channels, private threads (DEV-02), backfill, shared alerts and consent were already kept from AI and are unchanged.
- **Verification:** full `./mvnw test` → **376 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** with a real AI service (A-19, A-23, A-24; R-AI-01…08).
- **Pros / cons / limits:** pattern-based redaction covers common shapes, not every possible secret or a name typed without "@". Shortening retention doesn't shorten already-cached entries. A cross-posted message is summarized once per copy (key includes the message). Vendor data terms (R7) still open.
- **Status:** committed `70a6bc4` on `feature/capability-improvements`, merged into `main` and pushed. Open: live A-19, A-23, A-24 and R-AI-01…08; vendor terms (R7).

### W-38 · 2026-12-22 · DEV-07: secret handling and policy
- **Request:** "start working on DEV-07".
- **Situation:** DEV-07 asks that secrets are never stored or printed, that the bot token exposed in chat is reset, that public disclosures match what the bot does (including which AI services get data), and that tests use synthetic content and consenting accounts. The policy checklist still described only TypeSafe Jev and the pre-DEV-06 redaction.
- **Use case:** the owner can show, before wider testing, that no secret is leaking and what still blocks a real server.
- **Steps taken:**
  - Scanned the full git history for 10 secret shapes, printing only file and commit: 3 hits, none real (two synthetic DEV-06 test values, one Google Research URL in `docs/library/references.md`). `.gitignore` covers `.env*` and `live-feed.local.json`.
  - Checked every settings object holding a secret (Discord token, OAuth client secret, `CONTENT_KEY`, AI keys): all mask it. Added guards: `SecurityPropertiesTests` (key never printed; bad key fails startup without echoing it) and `LogHygieneTests.noEndpointThatCouldPrintSecretsIsExposed_DEV07` (only health, info, prometheus). My first test claimed `SecurityProperties` leaked the key; that was wrong (it already had a masking `toString`, which I had missed), and the test was corrected.
  - Compared, by SHA-256 only, the token in `bot/.env` with token-shaped strings in this project's saved chat transcript: **the current token is the exposed one — not reset.**
  - Docs: `bot/docs/policy-checklist.md` §A (third-party AI row now names Jev and Claude/ChatGPT and the DEV-06 redaction; new rows on our own secrets and no self-bots), §B (token reset item with today's check; consenting accounts and servers); `bot/docs/live-testing.md` rules (consenting accounts; never a real secret in a test message); chapters 05, 06 (R10 status, DEV-07 status), 08 (gate), 10; change log; test counts 376 → 379.
- **Output:** a recorded audit with no finding, a current policy checklist, and one clear blocker owned by the owner.
- **Scenarios covered:** secrets in history, in printed settings, in logs, in startup failures, in exposed endpoints; token still exposed.
- **Verification:** full `./mvnw test` → **379 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not verifiable by me: the token reset itself, vendor terms, consent records.
- **Pros / cons / limits:** the code side is confirmed and guarded. DEV-07 stays open until the owner resets the token, reviews the AI vendors' terms (R7) and records consenting accounts and servers.
- **Status:** committed `a1bde11` on `feature/capability-improvements`, merged into `main` and pushed. Blocked on the owner: token reset (R10), vendor terms (R7), consent records.

### W-39 · 2026-12-22 · DEV-08: an incident is resolved only when someone really says so
- **Request:** "start working on DEV-08".
- **Situation:** `ClusterService.resolves` matched words anywhere (*resolved, recovered, back to normal, back up, fixed, all clear, rolled back*), so "Redis is not fixed", "is it fixed?", "should be fixed tomorrow", "we are not back to normal", quoted old messages and "could be recovered" closed an incident and cancelled alerts still waiting to go out (`RESOLVED_BEFORE_SEND`). After a resolution, any reply — "thanks team" — reopened the incident as an escalation.
- **Use case:** members aren't silently denied an outage alert because someone asked whether it was fixed; and a "thank you" after a fix doesn't re-alert anyone.
- **Steps taken:**
  - Tests first: new `ResolutionTests` (chapter 11's R-CTX-01…09 phrases plus variants): 15 failed. `ConversationContextTests`: `notFixedLeavesTheIncidentOpen_DEV08` and `chatterAfterAResolutionDoesntReopenIt_DEV08` failed.
  - `ClusterService.resolves`: quoted lines dropped; still-broken evidence wins; per sentence, a resolution term counts only if not a question, not negated in the 3 words before it, and with no hedge/plan/condition before it. Terms gained "no longer down" and "all good". Reopening requires the new message to be an incident or security alert.
  - Review of my own change: "to" in the hedge list would have blocked "we had to restart, now resolved" — removed and pinned with a case (plus "it needs to be fixed…" as a non-resolution).
  - Docs: chapters 02 (§2.8 and DEV-08), 04, 05, 06, 08, 10; change log; live cases I-14, I-15 (checklist 228 → 230); test counts 379 → 407.
- **Output:** "Redis is not fixed, still seeing 500s" keeps the incident open and the pending DM goes out; "great, thanks team!" after a fix leaves it resolved; "Redis down again, 500 errors for everyone" reopens it.
- **Scenarios covered:** resolved: fixed/rolled back, all clear, back up, recovered, no longer down, emoji; not resolved: negation, questions, plans and hopes, conditions ("once it's fixed"), quotes, "thought it was fixed… still down", failed rollback/fix, uncertain wording. Reopen on fresh evidence only.
- **Verification:** full `./mvnw test` → **407 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (I-14, I-15; R-CTX-01…09).
- **Pros / cons / limits:** precise and explainable; errs towards keeping incidents open. English word rules only (other languages, sarcasm still misread). Which incident is resolved and cross-post sharing are DEV-09.
- **Status:** committed `e4a60f4` on `feature/capability-improvements`, merged into `main` and pushed. Open: live I-14, I-15 and R-CTX-01…09.

### W-40 · 2026-12-22 · DEV-09: telling incidents apart
- **Request:** "start working on DEV-09".
- **Situation:** every incident or security alert in a channel within 60 minutes joined one incident (fingerprint = server, channel, thread, kind). A second, unrelated outage could be merged ("you were notified about the same thing"), a fix for one closed both, and two alerts with the same wording for different services merged. Any reply counted as a confirming reporter, including "works for me". An edit of the original report after the fix, or an older report caught up after downtime, reopened the incident.
- **Use case:** on a busy incident channel, each outage gets its own alert and its own resolution; denials don't push a suspected incident to everyone; edits and replays don't re-alert.
- **Steps taken:**
  - Tests first (`ConversationContextTests`): two outages in one channel, templated outages for different services, denials, edit after the fix, older caught-up report — 5 failed. Guards: a same-outage follow-up still joins, one replier counts once. My first guard used "redis still down, checkout errors climbing", which doesn't join even today: the classifier reads it as OTHER — recorded as **P71** (open) and replaced the guard text with a follow-up classified as an incident.
  - Flyway **V11** (`event_cluster.entities`, `deniers`, `resolved_at`). `ClusterService`: `entities(text)` and `sameIncident` (join only on a shared specific name, or when one side names nothing); edits join their previous revision's incident; reopening needs a severe, non-edit message posted after the resolution; otherwise a resolved incident stays resolved with no escalation; `denies(text)` records deniers, excluded from reporter counts.
  - Mutation check: with name matching, the chronology rule and denials switched off, exactly the 5 new tests failed.
  - Docs: chapters 02 (§2.8, DEV-09), 04, 05, 06, 08, 10; change log (+ V11); review finding P71; live cases I-16, I-17 (checklist 230 → 232); test counts 407 → 414.
- **Output:** "Production Redis is down…" and "Payment gateway is down…" in #incidents are two incidents; "fixed, we rolled back" in reply to the Redis one leaves the payment outage open. "works for me" + "fine here" don't confirm "is checkout failing for anyone else?".
- **Scenarios covered:** concurrent outages, templated alerts per service/region, vague reports, follow-ups, denials, repeated repliers, edits and replays after a fix; existing reply/thread/cross-post/confirmation behaviour unchanged.
- **Verification:** full `./mvnw test` → **414 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (I-16, I-17; R-CTX-10…15).
- **Pros / cons / limits:** word-based identity — two messages about one outage with no shared name become two incidents (two DMs); two outages sharing a name still merge. No explicit suspected/confirmed/reopened states; cross-posts still share one state. P71 open.
- **Status:** committed `5753ea0` on `feature/capability-improvements`, merged into `main` and pushed (2026-12-23). Open: live I-16, I-17 and R-CTX-10…15; P71.

### W-41 · 2026-12-23 · DEV-10: key facts in DMs and Why?
- **Request:** "start working on DEV-10"; asked how facts should be used, the owner chose **show them in DMs and Why?**.
- **Situation:** messages' facts (deadlines, meeting times, changes, owners) were only used indirectly (deadline kind, time proximity raising urgency); members had to read the quote to find them, and an ambiguous "at 5" looked as precise as "Friday 5pm IST".
- **Use case:** a member sees at a glance what is due or what changed, and when the message leaves something open (day, am/pm, time zone) the bot says so instead of guessing.
- **Steps taken:**
  - Tests first: `FactExtractorTests` (R-LANG-01 moved meeting, 02 deadline with time zone, 03 ambiguous "at 5", 05 explicit owner and action item, 06 postponed release with old date invalid, cancellation; 6 messages from which nothing may be invented; no pings) and `DmComposerTests.aDmShowsTheKeyFacts_DEV10` failed against an empty extractor; `AlertSharingTests.whyShowsKeyFactsOnlyToMembersWhoCanOpenTheMessage_DEV10` failed.
  - New `text.MessageFacts` and `text.FactExtractor` (pattern-based, facts kept as written, notes for what a stated time lacks). `DmComposer.compose` shows `📌` facts after the quote (not `composeShared`). `InboxService.explain` appends them only when the member can open the message; the Discord **Why?** button and `/attention why` now use it (web already did).
  - Guards for behaviour that already worked: R-LANG-04 (request to someone else: bystander DIGEST, the person asked SUPPRESS) and R-LANG-08 (past report not urgent).
  - Docs: chapters 02 (§2.10 DM layout, §2.11, DEV-10), 04, 05, 06, 08, 10; change log; live cases U-47, F-15 (checklist 232 → 234); test counts 414 → 433.
- **Output:** e.g. *📌 Deadline: Friday 5pm IST*; *📌 Moved: 3pm → 5pm IST tomorrow*; *📌 Postponed to: next week (earlier date no longer valid)*; *📌 Owner: C · Action: C owns Redis config*; *📌 Deadline: at 5 (day not stated, am/pm not stated, time zone not stated)*.
- **Scenarios covered:** R-LANG-01…06 and 08 (07 relies on DEV-09); plain messages show nothing; "by the way", "fixed 3 bugs today" and requests produce no facts; facts never ping; shared alerts never show facts (DM or Why?).
- **Verification:** full `./mvnw test` → **433 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (U-47, F-15; R-LANG-01…08).
- **Pros / cons / limits:** visible value with no guessing; English patterns only, can miss other phrasings or pick the wrong of several times; owners only from explicit wording; facts not stored, no reminders, not in the digest yet. P71 still open.
- **Status:** committed `076ab9f` on `feature/capability-improvements`, merged into `main` and pushed. Open: live U-47, F-15 and R-LANG-01…08; P71.

### W-42 · 2026-12-23 · DEV-11: ready-made kinds of message
- **Request:** "start working on DEV-11".
- **Situation:** the bot had 14 built-in kinds; job posts, internships, scholarships and offers were classified OTHER, so nobody could follow them except by writing their own kind from scratch. "Security team workshop on phishing education" was classified as an active SECURITY_ALERT (urgency 0.70).
- **Use case:** members follow opportunities, maintenance, meeting changes, PR reviews and more with one click, without anyone else receiving them, and a security training announcement no longer looks like an attack.
- **Steps taken:**
  - Checked the classifier on chapter 11's R-LANG-09…18: jobs/internships/scholarships/offers → OTHER; security workshop → SECURITY_ALERT; maintenance, release, hackathon and the cancelled meeting already sensible.
  - Approach chosen: ready-made kinds that become members' own kinds (P67) — opt-in, editable, no change to the 14 built-in kinds or the decision contract.
  - Tests first (6 failed): presets valid; job post / scholarship / discount reach only the member who added the kind; `/attention events` offers the catalogue (existing exact-controls test updated); web workspace lists presets and adds one (second add refused); security workshop not an alert while a real phishing warning still is.
  - `profile.KindPresets` (12), `ProfileService.addPresetKind`; Discord multi-select "Add a ready-made kind…" in `/attention events` (opt-in checked; within Discord's 5 rows); web `kindPresets` + `POST …/custom-kinds/presets/{key}` + one-click chips in Message Kinds (static bundle `index-D5RMLekj.js`); SECURITY_ALERT negative cues for training phrases in `contracts/lexicon/event-types.json`.
  - Docs: chapters 02 (§2.3, §2.7, §2.16, DEV-11), 04, 05, 06, 08, 10; change log; live cases U-48, W-24 (checklist 234 → 236); test counts 433 → 439.
- **Output:** e.g. a member adds *Job postings*; "Backend engineer opening: remote, Spring Boot." reaches them as *your own kind of message “Job postings”*, nobody else.
- **Scenarios covered:** R-LANG-09, 13, 16, 18 directly; 10–12, 14, 15, 17 checked against the classifier (sensible already, or via ready-made kinds); duplicate add; 10-kind limit (shared checks); opt-in.
- **Verification:** understanding accuracy unchanged (golden 38/40 type; development 106/106; challenge 26/26, 20/20, 11/14). `npm run build` OK. Full `./mvnw test` → **439 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord and web (U-48, W-24; R-LANG-09…18).
- **Pros / cons / limits:** low risk, no contract change, useful at once; word-based (common words like "grant" or "spam" can over-match for members who chose them); not new built-in classifier types; uses the member's 10-kind room.
- **Status:** committed `9ddc9ba` on `feature/capability-improvements`, merged into `main` and pushed. Open: live U-48, W-24 and R-LANG-09…18.

### W-43 · 2026-12-23 · DEV-12: language coverage (and P72: a hidden compile error)
- **Request:** "start working on DEV-12".
- **Situation:** checked chapter 11's R-LANG-19…28 against the classifier: Gujarati "API down chhe" missed; Hindi "kal outage hua tha, ab sab theek hai" (happened yesterday) was a **critical** incident; a code block with `'production is down'` in a unit-test message was critical; a bare status-page link was an incident (from "incidents" in the URL); full-width text and "prod databse dwn" missed; P71 "redis still down…" missed. Already fine: Hindi "API abhi down hai", "SEV-1 🔴", a real stack trace, whole-word "api", French low confidence.
- **Use case:** a multilingual server (English mixed with Hindi or Gujarati) gets outage alerts for real outages and none for samples, old quotes, links or past events.
- **Steps taken:**
  - Tests first: `LanguageCoverageTests` (18 cases); 8 failed. Two of my first cases passed for the wrong reason (other incident words in the text) and were tightened so they test normalisation and typos alone.
  - `SignalClassifier.prepare`: NFKC; links removed; code blocks and quotes removed only when other text remains (pure code-block alerts still read — pinned by a guard); `context.json` `aliases` (romanised Hindi/Gujarati, typos) and `postposition_negators`; Hindi/Gujarati past markers; new INCIDENT cues ("still down", "down again", "errors climbing", "<service> down").
  - Corpus check: push precision showed 34/35 vs 37/38 earlier today; a run of `main` at the same time also gave 34/35 — the figure depends on the time of day (fixture quiet hours), not on this change.
  - **P72:** the `main` worktree for that comparison didn't compile: DEV-11's preset handler reused the variable name `key`. Hidden because the IDE compiles into the same `target/` with its own compiler (stubbing the broken method) and no test calls that handler. Fixed (variable renamed) and verified with `./mvnw clean test`; chapter 08 now says to use `clean`.
  - Docs: chapters 02 (§2.7, DEV-12), 04, 05, 06, 08, 10; change log; review findings P71 (fixed), P72; live cases I-18, I-19 (checklist 236 → 238); test counts 439 → 457.
- **Output:** "Production API down chhe…" → outage; "kal outage hua tha…" → not urgent; unit-test code block and bare link → not an outage; "redis still down, checkout errors climbing" → outage.
- **Scenarios covered:** R-LANG-19, 20, 21 (developer labels), 22, 23, 24, 25, 26, 27 (empty/link-only), 28 (normalisation, unknown language); P71.
- **Verification:** understanding accuracy unchanged (golden 38/40 type; development 106/106; challenge 26/26, 20/20, 11/14); corpus equal to `main`. **Clean build** `./mvnw clean test` → **457 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord (I-18, I-19); native review of Hindi/Gujarati.
- **Pros / cons / limits:** small, data-driven additions; no native scripts, short phrase list, fixed typo list; a mixed message is judged on its own words. Lesson: P72 — use a clean build before committing.
- **Status:** committed `4cf1e7b` on `feature/capability-improvements`, merged into `main` and pushed; `main` compiles from a clean checkout again. Open: live I-18, I-19 and R-LANG-19…28; native review.

### W-44 · 2026-12-23 · DEV-13: the decision rules pinned at every edge
- **Request:** "start working on DEV-13".
- **Situation:** the decision contract had 39 cases, with the 0.850/0.849 edge but not 0.450/0.449 or 0.650/0.649, no half-up rounding case, and several exception combinations from chapter 11's R-RULE-01…08 untested (always-notify with Quiet mode, hourly limit, caught-up messages, cooldown; Important-only with critical; low-confidence critical). Mute and ignore each had a test, but not against an always-notify keyword.
- **Use case:** the exact rules that decide DM, digest, inbox or nothing can't drift unnoticed, in Java or in the Python reference.
- **Steps taken:**
  - Wrote 12 cases (D040…D051) by hand from the policy, before running anything; ran both checkers: all pass — the implementation already matched the policy. Mutation check (inbox `>`, rounding `DOWN`): 14 cases fail, including the new D041 and D044, so the new cases guard edges the old ones didn't.
  - Guard `CandidateEngineTests.muteAndIgnoreBeatAnAlwaysKeywordUntilBothAreRemoved_DEV13` (R-RULE-02, 03).
  - Decision: no per-kind thresholds — DEV-13 requires held-out evidence and there is none.
  - Docs: contract-case count 39 → 51 in chapters 02, 04, 05, 08, the implementation audit, benchmark report and submission; chapters 02 (DEV-13), 04, 05, 06 (notes on two current-policy choices), 08, 10; change log; test counts 457 → 470.
- **Output:** 51 contract cases; e.g. D044: raw 0.8495 → 0.850 → DM; D045: 0.849498 → 0.849 → digest; D046: Quiet mode beats always-notify (inbox).
- **Scenarios covered:** R-RULE-01 (harness-assisted), 02–08 (contract + existing live cases U-15, U-31, U-55, U-56, U-70, U-71, L-06, L-08).
- **Verification:** clean build `./mvnw clean test` → **470 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED.
- **Pros / cons / limits:** stronger guard rails, no behaviour change. Two current-policy choices recorded for the owner: low-confidence critical → digest; always-notify still deferred by limit, cooldown and catch-up.
- **Status:** committed `3b27553` on `feature/capability-improvements`, merged into `main` and pushed.

### W-45 · 2026-12-23 · DEV-14: duplicate and conflicting rules
- **Request:** "start working on DEV-14".
- **Situation:** checked chapter 11's R-RULE-09…14 against the code: AND across a rule's parts, any/all words, validation and limits, drafts that expire and save nothing until Save, and channel access checked at save time (Discord and web) were already in place. Gaps: the same rule could be saved twice, and a rule that a *never* rule, mute or ignored channel would overrule was saved without a word — the override was silent.
- **Use case:** members understand why a rule they just made won't fire, and don't collect duplicates.
- **Steps taken:**
  - Tests first: duplicate refused; conflicts explained (and none for rules that share nothing, nor for a watched topic); the web returns `warnings` on draft and save and refuses a duplicate — 3 failed; guard: every part of a rule must match (R-RULE-09).
  - `ProfileService.addRule` duplicate check; `ProfileService.conflicts` (overlap = a shared specific part and no part set on both but different; warn only when one side is *never*; mutes/ignored channels vs alerting rules; always keywords vs *never* rules). Discord: warnings on the *Describe in words* draft and both save replies; web: `CustomRuleDto.warnings` on propose and save, shown as a warning notice (bundle `index-DSBccEpD.js`).
  - Docs: chapters 02 (§2.4, DEV-14), 04, 05, 06, 08, 10; change log; live cases R-16, W-25 (checklist 238 → 240); test counts 470 → 474.
- **Output:** e.g. with *“staging” → never notify me*, drafting *alert me right away when "staging" is down* shows *⚠️ Your rule “staging” (never notify me) covers some of the same messages, and never wins: those won't reach you.*; saving R-06's rule again: *You already have this rule: …*.
- **Scenarios covered:** R-RULE-09 (pinned), 10–13 (already in place), 14 (conflicts explained per member; decisions per member and server unchanged).
- **Verification:** `npm run build` OK; clean build `./mvnw clean test` → **474 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** live Discord and web (R-16, W-25).
- **Pros / cons / limits:** warnings, not blocks; overlap by shared parts, not exact message analysis; negative phrases and rule priority left for an approved spec.
- **Status:** committed `917d5fa` on `feature/capability-improvements`, merged into `main` and pushed. Open: live R-16, W-25 and R-RULE-09…14.

### W-46 · 2026-12-23 · DEV-15: feedback with a way back
- **Request:** "start working on DEV-15".
- **Situation:** feedback already changed nothing until **Apply**, buttons were signed and owner-only, and one row per decision kept the latest verdict (R-RULE-15, 18). Missing: a reason for "the bot misread this" (R-RULE-17) and any way to undo an applied suggestion (R-RULE-16).
- **Use case:** members can correct the bot and take back a change they regret, and nothing is ever learned or changed without their click.
- **Steps taken:**
  - Tests first (`LifecycleTests`): new reason recorded and changes nothing; mute suggestion undone exactly once, with a keyword changed meanwhile surviving and an audit row; hourly limit and the "not important" suggestion (here an important channel) undone to the exact earlier profile — 3 failed. My first version of the last test assumed the wrong suggestion; corrected to compare the whole profile.
  - Flyway **V12** (reason constraint, `feedback.undo`). `FeedbackService`: `WRONG_CLASSIFICATION` ("Wrong kind or urgency"); each suggestion carries its reverse as data, stored on apply; `undo()` applies it to current settings, clears it, audits. Discord: **Undo** button on the *Done* reply; web: `undo-feedback` endpoint and **Undo** button (bundle `index-C7-c5wgU.js`).
  - Docs: chapters 02 (§2.12, DEV-15), 04, 05, 06, 08, 10; change log (+ V12); live cases F-16, F-17, W-26 (checklist 240 → 243); test counts 474 → 477.
- **Output:** *Done: Mute the topic **api**…* → **Undo** → *Undone: Unmuted the topic **api** and watch it again.*; a second Undo: *Nothing to undo.*
- **Scenarios covered:** R-RULE-15 (per member), 16 (undo, per member and server), 17 (new reason; already knew / too many unchanged), 18 (unchanged guards).
- **Verification:** clean build `./mvnw clean test` → **477 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** the web undo path (no automated test possible in the current web test setup) and live Discord/web (F-16, F-17, W-26).
- **Pros / cons / limits:** exact, targeted undo; suggestions applied before this change can't be undone; the new reason doesn't capture the right kind.
- **Status:** committed `d578a96` on `feature/capability-improvements`, merged into `main` and pushed. Open: live F-16, F-17, W-26 and R-RULE-15…18.

### W-47 · 2026-12-23 · DEV-16: close calls that never get in the way
- **Request:** "start working on DEV-16".
- **Situation:** Jev's close-call question ran after commit on the message's lane thread (up to 3 s before the next message on that lane); a critical alert scoring just under the DM line counted as a close call and waited for Jev; a digest built during the hold could include an item Jev then turned into a DM; a failed settle left the item in the digest only by accident (R18).
- **Use case:** a slow or failing AI service never delays outage alerts or any other message, and members never get the same item both in a digest and as a DM.
- **Steps taken:**
  - Tests first: critical alert at 0.828 is not a close call; held item not in the digest while Jev is asked; unsettled item falls back to the digest after 2 minutes; a late "now" after the digest changes nothing — 4 failed. New `CloseCallWorkerTests` with a blocked Jev: posts return at once, the outage is decided at once, the held item settles when Jev answers; with the workers off (old inline behaviour) it fails after ~10 s.
  - `DecisionTable.closeCall` excludes critical; `AttentionEngine.scheduleCloseCalls` on a bounded pool (`attention.pipeline.close-call-threads` 2, `close-call-queue` 200; busy → rules' outcome, `attention.model.close_calls.skipped`); `DecisionQueries.pendingDigest` skips fresh held items; settle requires `digested_at is null`. `IntegrationTest` runs close calls inline.
  - Docs: chapters 02 (§2.17, DEV-16), 04, 05, 06 (R18 fixed), 08 (settings, metric), 10; change log; live case A-25 (checklist 243 → 244); test counts 477 → 482.
- **Output:** with Jev blocked for 10 s, posting the unclear message and an outage takes well under 3 s and the outage is IMMEDIATE at once; the held member gets a DM once Jev answers "now".
- **Scenarios covered:** R-AI-09 (critical not delayed), 11 (no prohibited downgrade; critical never asked), 12 (no digest + DM; deterministic fallback), 13 (failure/busy → rules' outcome; settle idempotent). R-AI-10 (summary vs urgent DM) relies on DEV-01's per-DM flow; unchanged.
- **Verification:** clean build `./mvnw clean test` → **482 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. **Not verified:** with real Jev (A-25).
- **Pros / cons / limits:** in-process workers (a restart mid-hold falls back to the digest after 2 minutes); the held member still waits up to Jev's timeout for a possible DM.
- **Status:** committed `9118b8a` on `feature/capability-improvements`, merged into `main` and pushed. Open: live A-25 and R-AI-09…13 with real Jev.

### W-48 · 2026-12-23 · DEV-17: the bot checks its AI keys
- **Request:** "start working on DEV-17".
- **Situation:** the bot couldn't tell whether an AI key worked: with the rejected Jev key (found by hand in W-28) every Jev call failed until the breaker opened, and nothing told the admin. The writer never stood in for Jev already (only Jev decides).
- **Use case:** the owner and admins see at once whether each AI service works, and a bad key costs no wasted calls.
- **Steps taken:**
  - Tests (they first failed to compile; then proven by mutation): `AiHealthTests` (rejected Jev → rules only, working writer stays on; unreachable ≠ rejected; nothing configured), Jev and OpenAI checks against the fake servers (200 / 401 / 503 / nothing listening), R-AI-14 in `AiHelpTests` (no Jev calls with a rejected key; summaries still work), `/admin status` line.
  - New `understanding.ProviderHealth`, `DecisionModel.check` / `WriterGateway.check` (Jev: one tiny noul question; OpenAI/Claude: free `/v1/models`), `DecisionModel.model()`, `understanding.AiHealth` (startup + every 6 h, one log line) implementing new `guild.AiStatusSource`; `Understanding` and `AiAssist` skip a service whose key was rejected; `/admin status` and the web admin page show the line (bundle `index-CQMycYBi.js`).
  - Ran the checks with the owner's real keys (temporary test, deleted; no key printed).
  - Docs: chapters 02 (§2.1, DEV-17), 04, 05, 06, 08, 10; change log; live cases A-26, O-08 (checklist 244 → 246); test counts 482 → 489.
- **Output:** `AI check: Jev (jev-1.16.0): key rejected (HTTP 401) — the rules decide alone · ChatGPT (gpt-6-luna): working`.
- **Scenarios covered:** R-AI-14 (Jev rejected, writer working), 15 (Jev only: no writer features — unchanged), 16 (writer only never decides — unchanged), 17 (Claude check by shared code, no key to test), 18 BLOCKED (no working Jev key).
- **Verification:** clean build `./mvnw clean test` → **489 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED; real keys: Jev 401, ChatGPT working.
- **Pros / cons / limits:** a new key needs a restart or the next check; one tiny Jev call per check; accuracy with Jev still unmeasured.
- **Status:** committed `f9a7d6e` on `feature/capability-improvements`, merged into `main` and pushed. Open: a working Jev key (R-AI-18), live A-26, O-08.

### W-49 · 2026-12-23 · DEV-18: AI spending rules that hold
- **Request:** "start working on DEV-18".
- **Situation:** the daily AI ceilings were counted in memory, so a restart started the day again from zero. One busy server could use the whole day's ceiling for every server. Any number of AI calls could run at once. Summaries had the same 3 s limit as Jev, while a real ChatGPT summary took about 2.8 s.
- **Use case:** the owner's AI spend stays within the set ceilings whatever happens; every server gets a fair share; a slow AI service never holds up the bot; summaries rarely time out.
- **Steps taken:**
  - Tests first: per-server share and `BUSY` in `ModelGateTests` (both failed first), restart in `DailyUsageTests`, summary timeout in `AiHelpTests` (both proven by mutation); `ScriptedWriter` records the timeout; `TestData.clean` empties `model_daily_usage`.
  - `ModelProperties.Governance` (summary timeout 6 s, per-server share 0.5, 4 at once; checked at startup); V13 `model_daily_usage`; new `understanding.DailyUsage` (database, or memory for unit tests); `ModelGate` uses it plus a per-provider semaphore (new results `SERVER_DAILY_LIMIT`, `BUSY`); `AiAssist.summarize` uses the summary timeout.
  - Settings `ATTENTION_AI_SERVER_SHARE`, `ATTENTION_AI_MAX_CONCURRENT` and `ATTENTION_SUMMARY_TIMEOUT` added to `application.yml`, `.env.example` and `compose.yaml`.
  - Docs: chapters 02, 04, 05, 06, 07 (incl. V13), 08, 10; live cases A-27, A-28 (checklist 246 → 248); test counts 489 → 493.
- **Output:** e.g. with the writer ceiling at 300, server A gets at most 150 summaries and drafts a day, then *rules alone* until 00:00 UTC (metric `result=SERVER_DAILY_LIMIT`), while server B still gets its own. Restarting the bot keeps the counts. A fifth call while 4 are running is skipped (`result=BUSY`).
- **Scenarios covered:** R-AI-19 (restart keeps the day's count), R-AI-20 (server share; other servers not starved until the shared ceiling), R-AI-21 (one summary per message for parallel DMs: unchanged, existing tests), R-AI-22 (schema checks on answers: unchanged, existing tests), R-AI-23 (timeout / breaker / busy → rules), R-AI-24 (feature switches: unchanged).
- **Verification:** clean build `./mvnw clean test` → **493 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** spend is bounded across restarts and spread fairly. A single-server bot gets only half of each ceiling unless the share is set to 1. Two small database updates per AI call. The concurrency limit is per instance. Old rows are kept.
- **Status:** committed `86c5fb6` on `feature/capability-improvements`, merged into `main` and pushed. Open: live A-27, A-28.

### W-50 · 2026-12-23 · DEV-19: large fan-outs reach everyone, in batches
- **Request:** "start working on DEV-19". Asked which behaviour; the owner chose **later batches for all** (ceiling 1000).
- **Situation:** only the strongest 200 members matching one message could get a DM; the rest got it in their inbox only, even for a critical outage (P48, R3).
- **Use case:** in a big server every member who follows outages hears about one, without the bot sending hundreds of DMs at the same moment.
- **Steps taken:**
  - Tests first: `FanOutBatchTests` (250 members, one muted, one blocked; failed with 200 of 248), boundary cases 199/200/201/250/1000/1001 in `CandidateEngineTests` (replacing the old cap test), **Why?** text in `SharedExplanationTests`; mutation (no delay) caught.
  - `CandidateEngine`: ceiling `MAX_RECIPIENTS = 1000`, batches of `CAP = 200`, `batch(i)`. `AttentionEngine`: every selected member decided normally; a DM in batch k waits k minutes (reason `CANDIDATE_BATCH:k+1`); close calls only for the first batch; metrics `attention.candidates.deferred` / `overflow`. `DeliveryService.enqueue` takes a delay. `Explanations`: batch line; overflow text says "more than 1000".
  - Docs: blueprint (§6.6, V-AUTH-06), review finding P48 resolved, security review R3; chapters 02, 03 (UC-41), 04, 05, 06, 07, 08, 10.
- **Output:** a Redis outage matching 250 members → 248 DM decisions (one muted, one blocked); 200 DMs at once, 48 about a minute later with *Why?: …sent in batch 2 of 200 members, about 1 minute after the first*.
- **Scenarios covered:** R-DEL-01 (199/200/201: every eligible member accounted for, no inbox-only because of rank), R-DEL-02 (blocked and muted never decided; quiet hours and caps from the normal decision), R-DEL-03 (a member past 200 still gets the DM, later; a muted one nothing). Past 1000 → inbox only.
- **Verification:** clean build `./mvnw clean test` → **500 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run on real Discord (it would DM real accounts).
- **Pros / cons / limits:** nobody misses an alert only because of rank; spam protection by pacing. Members 201–1000 wait 1–4 minutes; past 1000 still inbox only; Jev close calls only for the first 200.
- **Status:** committed `7672bcd` on `feature/capability-improvements`, merged into `main` and pushed.

### W-51 · 2026-12-23 · DEV-20: digests and combined DMs always fit Discord
- **Request:** "start working on DEV-20".
- **Situation:** nothing kept a DM within Discord's 2,000 characters. A digest of about 9 or more items was too long, so it never arrived and blocked later members' digests that minute (P73). A many-line message could make a DM too long. Digest and inbox lines could show a disguised link from member text. The test fake accepted any length.
- **Use case:** every member gets their digest and urgent DMs, however busy the day, and nothing in them is misleading.
- **Steps taken:**
  - Tests first (all failed): digest with 1/8/15/16 items, fake-link line, one failing digest, many-line DM, combined DM that would pass the limit, end-to-end combined DMs with a many-line alert. The test fake refuses over 2,000 characters.
  - `DmSender.MAX_CHARS`. `DmComposer`: plain-quote fallback and `combine` → `Combined(text, included)`. `Dispatcher` re-queues companions that didn't fit. `DigestService.compose` fits the digest, `runDue` isolates each member, and a `Fatal` result skips the day. `InboxService.line` makes text safe. `JdaDmSender` treats JDA's refusal as final.
  - Docs: chapters 02, 03 (UC-42), 04, 05, 06, 07, 08, 10; review finding P73; live cases F-18, F-19 (checklist 248 → 250).
- **Output:** a 16-item digest → one DM *Your daily digest · Acme (16)* with the lines that fit, then *…and N more in `/attention inbox`*; a 60-line outage still arrives, quoted plainly.
- **Scenarios covered:** R-DEL-04 (1/8/15/16 items, all counted, all in the inbox, under the limit, sent once), R-DEL-05 (long, multi-line, links, emoji; safe Markdown; per-item links), R-DEL-06 (combined items tracked; none lost), R-DEL-07 (items keep their own decision; Why/feedback in the inbox; access re-checked before sending, unchanged), R-DEL-08 (a failed send re-queues companions, unchanged; refusals not retried), R-DEL-09 (one digest per local date, unchanged, existing tests).
- **Verification:** clean build `./mvnw clean test` → **509 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** digests and DMs can't get stuck on length. A digest shows about 8–9 linked items; the rest are counted and wait in the inbox. Combined items have no buttons of their own.
- **Status:** committed `df3bece` on `feature/capability-improvements`, merged into `main` and pushed. Open: live F-18, F-19.

### W-52 · 2026-12-23 · DEV-21: message lifecycle checked end to end
- **Request:** "start working on DEV-21".
- **Situation:** duplicates, stale and unchanged edits, deletes and edit escalations were already handled, mostly tested at the journal level. A gap was found: the catch-up sweeper judged messages journaled without text as empty messages, so members who opted in later could get decisions about them (P74).
- **Use case:** members are never told about something the bot never read; edits and deletes behave the same whichever order they arrive in.
- **Steps taken:**
  - New `MessageLifecycleTests` (5, end to end). The text-less test failed first with 4 decisions; the other 4 pin behaviour that already worked.
  - `AttentionEngine.process`: a create or edit revision with no stored text is marked processed with no decision; new metric `attention.pipeline.no_text`.
  - Docs: chapters 02, 03 (UC-43), 04, 05, 06, 07, 08, 10; review finding P74; live cases L-13, L-14 (checklist 250 → 252).
- **Output:** an `@everyone` outage posted before anyone opted in → after opt-in and the sweeper: no decision, DM or inbox item; the next outage is handled normally.
- **Scenarios covered:** R-DEL-10 (same event twice: one revision, one outcome), R-DEL-11 (calm → severe escalation and typo fixes: existing tests; severe → calm before sending: no DM), R-DEL-12 (delete removes from the inbox; several deletes cancel every queued DM; a sent DM can't be recalled), R-DEL-13 (late older edit ignored), R-DEL-14 (no text → no decision), R-DEL-15 (downtime: new messages from the last hour caught up as before; missed edits and deletes not recovered, documented).
- **Verification:** clean build `./mvnw clean test` → **514 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** no phantom decisions, no wasted AI calls on empty text. Edits and deletes during downtime are still not recovered.
- **Status:** committed `e6911f4` on `feature/capability-improvements`, merged into `main` and pushed. Open: live L-13, L-14.

### W-53 · 2026-12-23 · DEV-22: a member's current choices win over queued DMs
- **Request:** "start working on DEV-22".
- **Situation:** just before sending, the dispatcher re-checked policy, scope, opt-in, quiet mode, closed DMs and access, but not a switch to Digest only or Important only (P75). Pause, forget, leave and the P70 recovery (Discord and web) already worked.
- **Use case:** a member who says "only the digest from now on" isn't interrupted by something queued a moment earlier; members on several servers control each separately.
- **Steps taken:**
  - New `MemberControlTests` (4, end to end, including a second server). The mode-switch test failed first; the others pin behaviour that already worked.
  - `Dispatcher.sendable` + `heldBackByMode`: the decision table's own rule at send time; a held-back DM moves to the digest (`DELIVERY_MODE_DEFERRED`, outbox `MOVED_TO_DIGEST`).
  - Docs: chapters 02, 03 (UC-44), 04, 05, 06, 07, 08, 10; review finding P75; live cases U-94, U-95 (checklist 252 → 254).
- **Output:** always-notify DM queued, member switches to Digest only → no DM, the item is in the next digest; a critical outage still arrives.
- **Scenarios covered:** R-DEL-16 (pause in S1, S2 unaffected, resume restores), R-DEL-17 (forget in S1 keeps S2; old buttons refused: existing F-14 test), R-DEL-18 (leave → nothing until opt-in again; others unaffected), R-DEL-19 (P70: existing tests; real-account check still open, U-75/U-76), R-DEL-20 (admin DMs/scope/intelligence off cancels queued DMs: existing; member mode change now applied before sending).
- **Verification:** clean build `./mvnw clean test` → **518 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** the current mode always wins. Other setting changes (mute, keywords, quiet hours) apply to new messages only. The critical threshold now lives in two places.
- **Status:** committed `542e517` on `feature/capability-improvements`, merged into `main` and pushed. Open: live U-94, U-95; P70 on a real account.

### W-54 · 2026-12-23 · DEV-23: "Why?" says what really happened
- **Request:** "start working on DEV-23".
- **Situation:** **Why?** already showed what matched, the score breakdown, the reasons and the AI's role, but it showed only the decision. A cancelled, refused or still-queued DM read *notified right away*; a held-back DM-worthy item read like a contradiction; `RULE_NEVER` had no words (P76).
- **Use case:** a member can always tell whether they were DMed, and if not, exactly why, from the same **Why?** in Discord and on the web.
- **Steps taken:**
  - Tests first: `ExplanationTests` (26, failed against a stub), plus one end-to-end case in `LifecycleTests` (proven by mutation).
  - `DeliveryService.status` (`DeliveryStatus`). `Explanations`: `headline` from the DM's real fate, the `NOT_SENT` wording, *it would have been a DM right away, but …*, the native-ping distinction, `RULE_NEVER`. `InboxService.explain` passes the delivery status.
  - Docs: chapters 02, 03 (UC-45), 04, 05, 06, 07, 08, 10; review finding P76; live cases F-20, F-21 (checklist 254 → 256).
- **Output:** *Why you saw this (a DM was planned but not sent: you had paused or left)*; *(added to your daily digest) … Decision: it would have been a DM right away, but it arrived during your quiet hours*.
- **Scenarios covered:** R-UI-01 (tier, matched rule, reason on DM, digest and inbox items), R-UI-02 (confidence, quiet hours, cooldown, cap, mode: no misleading DM label), R-UI-03 (native ping suppressed vs bot DM), R-UI-04 (other account or lost access: no details, unchanged), R-UI-05 (rules / Jev meaning / close call / second opinion named; writer never named as decider, unchanged).
- **Verification:** clean build `./mvnw clean test` → **545 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** explanations match what happened. The DM's own short line is unchanged; **Why?** doesn't mention the AI summary.
- **Status:** committed `86f1c63` on `feature/capability-improvements`, merged into `main` and pushed. Open: live F-20, F-21.

### W-55 · 2026-12-23 · DEV-24: the web never silently undoes a change made elsewhere
- **Request:** "start working on DEV-24".
- **Situation:** Discord and the web already share one store per member per server; admin edits are versioned; roles, admin routes and hidden channels are checked on every action. But the web saved whole sections with no check, so a page loaded before a change in Discord or another tab silently undid it when saving (P77).
- **Use case:** a member who uses both Discord and the web (or two tabs) never loses a change without noticing.
- **Steps taken:**
  - Test first: `WebDashboardTests.aStalePageCantOverwriteNewerSettings_DEV24` (failed: 200 and the Discord change lost).
  - `DashboardDtos`: optional `previous` on the five section saves. `MemberDashboardService.requireUnchanged` / `same` / `following`: per-section compare, 409 via the existing `UserError` handler.
  - Web: `api.ts` sends `previous`; `MemberWorkspace` keeps a `seen` copy (load, every save, kind changes) and reloads on 409; bundle rebuilt (`index-DCOhMjIA.js`).
  - Docs: chapters 02, 03 (UC-46), 04, 05, 06, 07, 08, 10; review finding P77; live cases W-27, W-28 (checklist 256 → 258).
- **Output:** saving topics from an old page → *Your topics were changed by someone else since this page loaded (in Discord or another tab). Nothing was saved; the page now shows the current settings.*; the page reloads.
- **Scenarios covered:** R-UI-06 (topic and kind edits in Discord, then web: same store, now no stale overwrite), R-UI-07 (rule drafts saved only on confirm: existing), R-UI-08 (admin settings, current role each action: existing), R-UI-09 (two tabs / Discord + web: refused, not overwritten), R-UI-10 (forbidden admin routes 403: existing), R-UI-11 (keyboard: live only, W-28), R-UI-12 (per-server state: existing).
- **Verification:** clean build `./mvnw clean test` → **546 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run in a real browser.
- **Pros / cons / limits:** no lost changes. A refused save must be redone; Discord menus left open aren't checked; no automated accessibility test.
- **Status:** committed `4a9ddb4` on `feature/capability-improvements`, merged into `main` and pushed. Open: live W-27, W-28.

### W-56 · 2026-12-23 · DEV-25: one inbox across your servers, and an optional combined digest
- **Request:** "start working on DEV-25". Asked two questions; the owner chose **web only** for the cross-server inbox and an **optional combined digest**.
- **Situation:** the inbox and the digest were per server only; a member on several servers had to open each server's page and got one digest DM per server.
- **Use case:** members active on several servers see everything that matters to them in one place, and can choose one daily digest instead of several.
- **Steps taken:**
  - Tests first: `CrossServerInboxTests` (5; the combined digest proven by mutation), plus a web test for the API (auth, validation, CSRF, preference).
  - V14 `member_preference`; `MemberPreferences` (deleted with the last server); `EnrollmentService.allFor`.
  - `InboxService.everywhere` (`Filter`, `Everywhere`, `Unavailable`).
  - `DigestService`: `prepare` / `deliver`, `sendCombined`, `composeCombined`.
  - Web: `GET /api/me/inbox`, `PUT /api/me/preferences`, `/inbox` forward; `AllServersInbox` page, route and server-list button; bundle `index-KEXzALe_.js`.
  - Docs: chapters 02, 03 (UC-47), 04, 05, 06, 07 (incl. V14), 08, 10, 11 (FUT-01/02 now implemented); live cases W-29, W-30 (checklist 258 → 260).
- **Output:**
  - **All servers inbox** with filters, and unavailable servers named.
  - **Combine my digests**: one DM *Your daily digest (2 servers, N items)* with a heading per server.
- **Scenarios covered:**
  - only authorized installed servers with opt-in;
  - filters by server, kind, outcome and time;
  - every item re-checked per server, with no cross-server context;
  - left, uninstalled or no-longer-member servers clearly unavailable;
  - the combined digest keeps each server's checks and is sent once a day;
  - per-server digests unchanged when combining is off;
  - the preference deleted with the member's last server.
- **Verification:** clean build `./mvnw clean test` → **552 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run in a real browser or on Discord.
- **Pros / cons / limits:** one place for everything, with fewer digest DMs if wanted. Web only; the combined digest uses the earliest digest time; the page cost grows with the number of servers.
- **Status:** committed `e1abcbc` on `feature/capability-improvements`, merged into `main` and pushed. Open: live W-29, W-30.

### W-57 · 2026-12-23 · DEV-26: follow-ups and incident timelines
- **Request:** "start working on DEV-26". Asked two questions; the owner chose **action list + timelines** and **web only**.
- **Situation:** the bot already extracted facts as written (DEV-10) and grouped incidents with their fix (DEV-09), but nothing showed a member what they still owe or how an incident went.
- **Use case:** a member sees requests that @mention them, stated deadlines and action items in one list (with the evidence and a link), marks them done themselves, and can see an incident's story from report to fix.
- **Steps taken:**
  - Tests first: `FollowUpTests` (7) and a web test.
  - V15 `follow_up_state`; `FollowUpService`; `InboxService.usableServers` (shared with DEV-25); `DecisionQueries.recentForFollowUps`, `clusterOf`, `cluster`; `JournalReader.clusterMessages`.
  - Web: `GET`/`PUT /api/me/follow-ups`, `/follow-ups` page (`FollowUps`), server-list button; bundle `index-Cgc-8EOR.js`.
  - Docs: chapters 02, 03 (UC-48), 04, 05, 06, 07 (incl. V15), 08, 10, 11 (FUT-03 implemented); live cases W-31, W-32 (checklist 260 → 262).
- **Output:** *Asks you · Deadline — you were @mentioned in a direct request (the kind of message was detected by the rules) · Deadline (as written): Friday 5pm IST*; *Action (as written): update the redis runbook · no owner stated*; an incident card *reported → fixed*.
- **Scenarios covered (FUT-03):** an owner shown as written (or "no owner stated"); a due date as written; cancellation as written; the fix in the timeline; timeline and links only for permitted messages; an unassigned task stays unassigned; revoked or deleted sources hidden; marks per member; forget clears them.
- **Verification:** clean build `./mvnw clean test` → **560 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run in a real browser or on Discord.
- **Pros / cons / limits:** evidence-based, nothing invented, no automatic actions. Needs an @mention to be "asks you"; not closed by replies; 14 days; web only.
- **Status:** committed `5372935` on `feature/capability-improvements`, merged into `main` and pushed. Open: live W-31, W-32.

### W-58 · 2026-12-23 · DEV-27: extra message sources, each off until an admin turns it on
- **Request:** "start working on DEV-27". Asked which sources; the owner chose all four: embed text, attachment file names, forum post tags, scheduled events.
- **Situation:** the bot read only a message's plain text (embeds, files and stickers only counted). An alert posted as an embed looked empty. Forum tags and scheduled events weren't read at all.
- **Use case:** servers whose alerts come from monitoring integrations, who share postmortems as files, use forum tags, or plan with Discord events can have those reach the right members, but only if the admin turns each on.
- **Steps taken:**
  - Tests first: `MessageSourcesTests` (4), a mapper test, `ScheduledEventListenerTests` (5), a guild-service test, an admin-command test; the existing setup-layout and web admin tests were extended.
  - V16; `GuildPolicy.Sources` / `readsSource`; `GuildService.setSources`.
  - `IncomingMessage.Extras`, `MessageMapper.extras` (rich embeds only), `IngestService.withSources`.
  - `ScheduledEvents`, `ScheduledEventListener`, `JournaledMessage.jumpUrl` for events, the JDA intent and cache flag; `Dispatcher` / `InboxService` use `readsSource`.
  - `/admin setup` button row, `/admin status` line; web `SourcesDto`, four switches; bundle rebuilt.
  - Docs: chapters 02, 03 (UC-49), 04, 05, 06, 07 (incl. V16), 08, 10, 11 (FUT-04), blueprint §4.1 intents; live cases S-20, S-21 (checklist 262 → 264).
- **Output:** `/admin setup` → *Extra sources: embed text **off** · attachment names **off** · forum tags **off** · scheduled events **off*** plus four buttons; an embed alert → Redis DM once *Embed text* is on; an event → *Scheduled event: Sprint planning · Starts: 2026-12-24 15:00 UTC* (then *moved from … to …*, *cancelled*).
- **Scenarios covered (FUT-04):**
  - each source works only when its switch is on;
  - link previews are never read;
  - unsupported formats (contents, reactions, voice) aren't read;
  - external events are skipped;
  - scheduled-event create, move and cancel are separate revisions;
  - stale admin edits are refused.
- **Verification:** clean build `./mvnw clean test` → **572 tests, 0 failures, 1 skipped** (49 s); `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run on Discord.
- **Pros / cons / limits:**
  - Alerts posted as embeds now work, and every source is explicitly off by default.
  - External events are skipped.
  - Whatever is turned on is stored and shown like message text.
  - The new (non-privileged) intent needs a restart.
- **Status:** committed `d580fdf` on `feature/capability-improvements`, merged into `main` and pushed. Open: live S-20, S-21.

### W-59 · 2026-12-23 · DEV-28: your own timing controls
- **Request:** "start working on DEV-28". Asked which controls; the owner chose all four: snooze a rule, remind me, temporary interests, rule priority.
- **Situation:** a member could only add, change or remove settings; nothing paused, expired or reminded. Per-server digests already existed (DEV-25).
- **Use case:** in a busy week a member pauses a rule, follows something for a few days, keeps a rule's matches for the digest, and asks for a reminder at a time they choose, without being DMed more than they asked.
- **Steps taken:**
  - Tests first: `TimingControlsTests` (6; three proven by mutation) and a web test.
  - V17.
  - Profiles: `ProfileService.load(forMatching)`, snooze/resume/snoozes, temporary add/list/remove/purge.
  - Rule priority: `CustomRule.Action.DIGEST`, `Reason.CUSTOM_DIGEST`, the digest-only cap in `AttentionEngine`, explanations, Discord `RuleForm` option.
  - Reminders: `ReminderService`; `QuietHours` public plus `endAfter`; `JournalReader.current`.
  - Web endpoints and UI (snooze select and badge, kind snooze, temporary form, rule option, reminder picker); bundle rebuilt.
  - Docs: chapters 02, 03 (UC-50), 04, 05, 06, 07 (incl. V17), 08, 10, 11 (FUT-05); live cases F-22, F-23 (checklist 264 → 266).
- **Output:** *Snoozed until …* / **Resume**; *keyword deploy until …*; *your rule **Kraken digest** is set to only in your digest*; *⏰ Reminder you asked for · Acme …*.
- **Scenarios covered (FUT-05):**
  - snoozing one rule leaves other members unchanged;
  - a reminder at an explicit future time honours the time zone, quiet hours, Quiet mode, and a deleted or cancelled source;
  - no unsolicited reminders;
  - a temporary interest expires;
  - a digest-only rule never DMs by itself, while critical still does.
- **Verification:** clean build `./mvnw clean test` → **579 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** precise control without new noise. Ends take up to 5 minutes; snooze is for own rules and kinds only; mostly web only.
- **Status:** committed `5cf7a43` on `feature/capability-improvements`, merged into `main` and pushed. Open: live F-22, F-23.

### W-60 · 2026-12-23 · DEV-29: search and saved items
- **Request:** "start working on DEV-29". One sensible design (web, the All servers inbox from DEV-25), stated and built.
- **Situation:** a member could filter their inbox (DEV-25) but not search it, and couldn't keep an item past the 7-day inbox.
- **Use case:** find "that Redis thing" across servers, and keep a few items for later, without the bot copying message text or showing anything the member can't open.
- **Steps taken:**
  - Tests first: `SearchAndSavedTests` (4; visibility re-check proven by mutation) and a web test.
  - `InboxService.Filter` (text, topic, saved) and the search and saved paths in `everywhere`; V18 `saved_item`; `SavedItems` (save, unsave, keys, hourly purge, forget).
  - Web: `q`/`topic`/`saved` parameters, `PUT`/`DELETE /api/me/saved`, `EverywhereItemDto.messageId` and `saved`; search box, topic filter, *Saved only*, ☆/★ Save; bundle rebuilt.
  - Docs: chapters 02, 03 (UC-51), 04, 05, 06, 07 (incl. V18), 08, 10, 11 (FUT-06); live cases W-33, W-34 (checklist 266 → 268).
- **Output:** search `redis` → the Redis items from both servers; **Saved only** → the saved item, even after the 7 days, until its message is deleted.
- **Scenarios covered (FUT-06):**
  - search by kind, server, topic and time;
  - someone who can't open the channel doesn't find its messages;
  - after a role is revoked or a message deleted, results are gone;
  - saved items follow the source's retention and are references only.
- **Verification:** clean build `./mvnw clean test` → **584 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run in a real browser.
- **Pros / cons / limits:** no second copy of text, everything re-checked. Search is read-time (cost grows with servers); kept text only; last 7 days or saved items; web only.
- **Status:** committed `3c53506` on `feature/capability-improvements`, merged into `main` and pushed. Open: live W-33, W-34.

### W-61 · 2026-12-23 · DEV-30: richer meaning matching measured, not adopted
- **Request:** "start working on DEV-30". Asked which approaches; the owner chose a rules baseline, local similarity and OpenAI embeddings (synthetic text only), and to add a winner off by default only if it clearly wins.
- **Situation:** meaning matching relied on Jev (key rejected). The corpus is generated from the rules' own word lists, so it can't show what rules miss.
- **Use case:** decide, with numbers, whether a richer matcher is worth its cost, privacy and false-match risk.
- **Steps taken:**
  - Frozen synthetic held-out set `contracts/semantic/topic-meaning.json` (93 cases, tune / holdout).
  - `SemanticBenchmarkTests` (offline, pinned) using the real rule matching. `FuzzyTerms` local matcher, kept in test code since it's not adopted.
  - `SemanticEmbeddingsLiveTests` (tag `live`; one run with the owner's OpenAI key, never printed); `pom.xml` excludes `live`.
  - Raw results in `bot/docs/benchmarks/2026-12-23-semantic-*.json`; `benchmark-report.md` §4b.
  - Docs: chapters 02, 03 (UC-52), 04, 05, 06, 07, 08, 10, 11 (FUT-07 run).
- **Output:** rules F1 0.226; local fuzzy 0.395 but 4 of 16 unrelated messages matched and 455 vs 305 corpus false topics; embeddings 0.690 (other-words recall 0.867) but 522 corpus false topics; 12,467 tokens.
- **Scenarios covered (FUT-07):**
  - the rules baseline vs new engines on a frozen fixture and held-out wording;
  - nothing grants permission or uses hidden metadata (matching only; access rules untouched);
  - no persistent embeddings.
- **Verification:** clean build `./mvnw clean test` → **586 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED; one live embeddings run as above.
- **Pros / cons / limits:**
  - An honest, repeatable baseline that shows a real gap the rules leave.
  - No method met the bar.
  - One author, synthetic text, incomplete corpus labels.
- **Status:** committed `0267eb5` on `feature/capability-improvements`, merged into `main` and pushed. Open: R7 vendor review; Jev measurement once its key works; a real-data evaluation if the owner wants to pursue embeddings.

### W-62 · 2026-12-23 · DEV-31: guided templates and accessibility
- **Request:** "start working on DEV-31". Asked about localization; the owner chose templates with English only.
- **Situation:** new members had to pick topics, kinds and a mode from scratch. Some web toggles didn't tell screen readers whether they were on, and notices could appear in a region created at that moment (not always announced).
- **Use case:** a developer, designer, moderator, founder or student gets a sensible head start, still decides everything themselves, and can do it with a keyboard or a screen reader.
- **Steps taken:**
  - Tests first: `SetupTemplatesTests` (3) and a web test.
  - `SetupTemplates`; `AttentionCommands.setupRows(options, draft)` with the template menu and the `setup-template` handler (draft only).
  - Web: `setupTemplates` in the workspace, onboarding template buttons, `aria-pressed` on toggles, a named topic group, an always-present live region, `.sr-only`; bundle rebuilt.
  - Docs: chapters 02, 03 (UC-53), 04, 05, 06, 07, 08, 10, 11 (FUT-08); live cases U-96, W-35 (checklist 268 → 270).
- **Output:** `/attention setup` → **Start from a template** → *Template: Developer — Outages, deploys, CI and requests to you… Nothing is saved yet.*; the web buttons fill in the form; the toggles read *pressed / not pressed*.
- **Scenarios covered (FUT-08):**
  - choose a template, then edit and confirm before opt-in;
  - cancel leaves you not opted in;
  - keyboard and screen-reader flow (manual case W-35);
  - forget is unchanged;
  - locale review: English only by choice.
- **Verification:** clean build `./mvnw clean test` → **590 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run live.
- **Pros / cons / limits:** faster, explicit setup and better screen-reader support. English only; no automated accessibility test.
- **Status:** committed `588652b` on `feature/capability-improvements`, merged into `main` and pushed. Open: live U-96, W-35.

### W-63 · 2026-12-23 · Live test scenarios reviewed for missing cases
- **Request:** "review the live test scenarios file for missing cases".
- **Situation:** the checklist had 270 cases. DEV-01, DEV-07 and DEV-13 had no case. Several DEV-18…31 features were covered on one surface only, or not at all.
- **Use case:** whoever runs the live tests can check every feature that a real Discord server can show, without guessing.
- **Steps taken:**
  - Compared every feature and DEV item with the cases (ids, item tags and key behaviours), and checked each table row's column count against its header.
  - **Fixed:**
    - S-20, S-21 (one cell short) and U-94…U-96 (one cell too many) rendered in the wrong columns.
    - Cases W-31…W-33, F-22, S-24, A-27 and A-29 used C as an opted-in member, but the accounts table defines C as never opted in. Added account **D** (a second opted-in receiver) and used it there; W-32's D now pauses first so it isn't alerted.
  - **Added 16 cases:** S-22 (forum tags), S-23 (link previews and non-allowed bots never read), S-24 (event in a private voice channel), S-25 (stale admin edit), U-97 (snooze an own kind), U-98 (temporary topic), U-99/U-100 (record current behaviour for the owner's DEV-13 decision), U-101 (Important only while a DM waits), R-17 (*Only in my digest* from Discord), L-15 (bulk delete), F-24 (Discord ping vs bot DM, plus Follow-ups), F-25 (dismiss, and a reminder after an edit), W-36 (combined digest with one server's DMs off, bot removed), A-29 (DEV-01: access removed while the AI summary is prepared), O-09 (DEV-07: token reset).
  - Added a note on what isn't tested live on purpose (DEV-19 large fan-outs, the DEV-30 benchmark).
  - Updated the counts in the report (270 → 286) and the A and O ranges.
- **Output:** 286 cases, every table row with the right number of columns, no duplicate ids.
- **Scenarios covered:** see the list above. Expected results were checked against the code (e.g. W-36: a combined digest with one server left is that server's normal digest).
- **Verification:** a script checked the column counts, duplicates and totals (286). No code changed, so the test suite is unchanged (590 passing at its last run, 2026-12-23).
- **Pros / cons / limits:**
  - **Found:** members can't turn off "skip a second notification when Discord pings" (no control exists); noted in chapter 06.
  - L-15 needs a bot that bulk-deletes.
  - The cases are still not run.
- **Status:** committed `8ddbd02` on `feature/capability-improvements`, merged into `main` and pushed.

### W-64 · 2026-12-23 · Setting: also DM me when I'm @mentioned
- **Request:** "add a setting to turn off skip native pings".
- **Situation:** found in the checklist review (W-63): when a member is @mentioned, the bot never DMs them on top of Discord's ping, and there was no way to change it (database default, no control).
- **Use case:** members who want every mention in their bot DMs (and inbox flow) can have it; everyone else keeps one notification per mention.
- **Steps taken:**
  - Tests first: one end to end (skipped by default, then DMed after the switch), one for the Discord text, one for the web.
  - `EnrollmentService.setSkipNativePings`; Discord `notify-pings` button and text; web DTO and request fields plus a Delivery-tab switch; **Why?** wording; bundle rebuilt.
  - Docs: chapters 02, 04, 05, 06 (gap resolved), 07, 08, 10; live cases F-24 updated and U-102 added (checklist 286 → 287).
- **Output:** `/attention notifications` → *When you're @mentioned, Discord pings you and the bot doesn't DM you again.* plus the button **Also DM me when I'm @mentioned**; after clicking, *…and the bot DMs you too.*
- **Scenarios covered:** default unchanged; the switch on → bot DM too, under the usual settings; switched back → skipped again; web and Discord show the same choice; an older web page's save isn't refused because of the new field.
- **Verification:** clean build `./mvnw clean test` → **593 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run on Discord.
- **Pros / cons / limits:** a choice members lacked, with no schema change. The setting is per server (like the other notification settings).
- **Status:** committed `37278b1` on `feature/capability-improvements`, merged into `main` and pushed. Open: live U-102.

### W-65 · 2026-12-23 · Live test scenarios: every role, permission and channel case
- **Request:** "make sure all kinds of cases and scenarios are covered … test multi user roles, requirements, permissions, private, public, category of channel, each and every thing".
- **Situation:** section 1 already covered category inheritance and syncing, channel overrides, allows across roles, Administrator, the owner, member overrides, public and private threads, forums, announcement, voice and media channels, live role removal, timeout, leaving and the bot's own access (31 cases).
- **Steps taken:**
  - Compared Discord's permission model and the bot's access check (`JdaMemberAccess`: *View Channel*; voice and stage channels also need *Connect*; private threads need membership or *Manage Threads*) with the cases.
  - Added a new **§1.7 (P-60…P-78, 19 cases):** role order; a deleted access role; a role deny over an @everyone allow; a category-level member deny on synced channels; Read Message History denied; a stage channel; voice without Connect; age-restricted channels (record); a public thread in a private channel; an archived thread; being removed from a private thread; a role mention and @here without access; access gained after posting (never back-filled); kick and ban; a channel deleted right after posting; the category deleted; one message with two members' different access; a paused member.
  - Added **S-26…S-28:** a new channel in each scope mode; the channel picker has no categories, voice or stage; Administrator without a separate Manage Server.
  - Checked every row's column count and that no id repeats; updated the report counts.
- **Output:** 309 cases.
- **Found:** age-restricted channels have no special handling (chapter 06, P-67), a decision for the owner.
- **Verification:** a script checked the columns, duplicates and total. No code changed (593 tests at the last run, 2026-12-23).
- **Status:** committed `b68913b` on `feature/capability-improvements`, merged into `main` and pushed.

### W-66 · 2026-12-23 · Age-restricted channels excluded by default, with an opt-in
- **Request:** "exclude age-restricted channels by default with an opt-in". Asked who opts in; the owner chose **admin and each member**.
- **Situation:** found in W-65 (P-67): age-restricted (NSFW) channels were treated like any channel a member could view, so DMs could show their text outside Discord's age gate.
- **Use case:** servers with age-restricted channels don't push their content to anyone by default. A server that wants it, and the members who want it, can opt in.
- **Steps taken:**
  - Tests first: `AgeRestrictedTests` (3; three mutations caught); admin, member and web tests extended.
  - V19. `Sources.ageRestricted`, `Enrollment.ageRestrictedOptIn`, `setAgeRestrictedOptIn` / `ageRestrictedOptIns`, `MemberAccess.ageRestricted` (JDA `isNSFW`).
  - The four checks: ingest, candidates, send time, reading.
  - Discord buttons and text; web DTOs (nullable for older clients; a 400 for an older admin save was found and fixed) and two switches; bundle rebuilt.
  - Docs: chapters 02, 04, 05, 06 (resolved), 07 (incl. V19), 08, 10; live cases P-67 updated and S-29 added (checklist 309 → 310).
- **Output:** by default, nothing from age-restricted channels; with the admin on, only members who opted in; turning either off cancels waiting DMs and hides the items.
- **Verification:** clean build `./mvnw clean test` → **596 tests, 0 failures, 1 skipped**; `npm run build` OK; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. Not run on Discord.
- **Pros / cons / limits:**
  - Safe by default, and two explicit choices are needed.
  - Items stored before an admin turns it off stay stored until their normal retention, though hidden.
  - Discord's own age verification isn't checked; the member's opt-in stands in for it.
- **Status:** committed `93c5e7d` on `feature/capability-improvements`, merged into `main` and pushed. Open: live P-67, S-29.

### W-67 · 2026-12-23 · Code organisation refactor (no behaviour change)
- **Request:** "organize all the code properly, each and every file and folder, make sure reusable code, no duplication, one file not more than 500 to 600 lines … first do R&D how developers organize code". After the research the owner approved five steps: "go ahead with all five steps".
- **Situation:** the backend already used package-by-feature (15 Spring Modulith modules). The problems were measured: 10 files over 476 lines (the largest `MemberWorkspace.tsx` 1,871, `WebDashboardTests` 800, `MemberDashboardService` 700); 7 copies of the "no pings / no links" escaping; 3 copies of the cross-server decision scan; 17 repeated member-plus-opt-in checks in the web service; a five-way copy of the admin source toggle; repeated test setup (38 files) and message building (47 times in 33 files); a duplicated inbox card and banner in the web UI.
- **Use case:** developers find code by feature, read files that fit on a screen, and fix escaping or access checks in one place.
- **Steps taken:**
  - **Step 1 (shared helpers):**
    - new `text/SafeText` (`noPings`, `noLinks`, `inline`, `quote`) replaces the 7 copies in `DmComposer`, `InboxService`, `ReminderService`, `MessageFacts` and `AiAssist`;
    - `DecisionQueries.recentUpTo(...)` replaces the 3 scan loops in `InboxService` and `FollowUpService`;
    - `MemberDashboardService.requireMemberEnrolled(...)` replaces the 17 check pairs;
    - `GuildPolicy.Sources.toggle(key)` replaces the five source cases in `AdminCommands`.
  - **Step 2 (split large Java files):**
    - `web/MemberDashboardService` (700 → 172: server list, workspace, opt-in, pause, resume, forget, preferences) plus `MemberSettingsService` (255: topics, keywords, channels, kinds, notifications, rules, snoozes, temporary interests), `MemberInboxService` (245: inbox pages, saved items, follow-ups, reminders, feedback), `MemberChecks` (the member-and-opted-in check and server names) and `MemberViews` (static mapping and parsing); `DashboardController` routes to the three services, with the same URLs;
    - `enrollment/AttentionCommands` (605 → 370: command and component handlers) plus `AttentionViews` (268: text, menus, buttons, forms);
    - `profile/ProfileService` (584 → 462) plus a new public `ProfileTimingService` (155: DEV-28 snoozes and temporary interests);
    - `delivery/Dispatcher` (501 → 473): its nested `TokenBucket` moved to its own file. (Extracting the send checks was planned, but they share five dependencies and the delivery state with the loop, so the split would only add wiring; the file is under 500 without it.)
    - tests updated only for the moved names (`AttentionViews.*`, `ProfileTimingService`, `TokenBucket`).
  - **Step 3 (tests):**
    - `TestMessages.live(...)` builds a plain live message (19 hand-written 19-argument constructions in 17 files replaced; the 28 that differ on purpose (edits, replies, backfill, extras) stay explicit so the test shows what's special);
    - `TestData.reset(...)` replaces the same five reset lines in 25 test classes;
    - `WebDashboardTests` (801) split into `WebTestSupport` (shared setup) plus `WebMemberSettingsTests` (8), `WebMemberInboxTests` (3), `WebSessionTests` (10) and `WebAdminTests` (1): 22 tests, as before;
    - `AiHelpTests` (594) split into `AiTestSupport` plus `AiMatchingTests` (11), `AiCloseCallTests` (8) and `AiSummaryTests` (13): 32 tests, as before;
    - `bot/docs/security-review.md` points to the new class names. Older report entries keep the names they had then.
  - **Step 4 (web UI), done in a separate worktree in parallel and then brought in:**
    - `features/member/` (`MemberWorkspace` shell 198 lines, `useMemberWorkspace` hook, one file per tab, `OptInPanel`, `ModeChoices`) replaces the 1,871-line `MemberWorkspace.tsx`;
    - `features/admin/` (shell, hook, Policy, Topics, Sharing and Audit tabs) replaces the 790-line `AdminWorkspace.tsx`;
    - `features/inbox/`, `features/followups/`; `shared/` for the duplicated pieces (`TabButton`, `OptionCard`, `ChannelLabel`, `UnavailableBanner`, `InboxItemParts`, `toggle()`, which replaced 9 identical toggles; the 4 add-only cases stay as they were);
    - `api.ts` and `types.ts` split into `api/` and `types/` by area; `index.css` into `styles/`.
    - Unsaved edits keep their state across tabs because the state stays in the page hook.
  - **Step 5 (Python tools):** checked; the largest is `check_contracts.py` at 398 lines, so no change.
- **Verification:** step 4 → `npm run build` OK, reproducible (same bundle hashes here as in the worktree; CSS byte-identical, JS 338.63 → 342.28 kB); every user-visible string, class and aria label of the old components is still present (script check); clean build `./mvnw clean test` → **596 tests, 0 failures, 1 skipped**; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED. The UI was not clicked through in a browser. Step 3 → clean build `./mvnw clean test` → **596 tests, 0 failures, 1 skipped**; the split classes hold the same 22 web and 32 AI tests. Step 2 → clean build `./mvnw clean test` → **596 tests, 0 failures, 1 skipped**; every main Java file is now under 500 lines (largest `AttentionEngine` 476). Step 1 → clean build `./mvnw clean test` → **596 tests, 0 failures, 1 skipped** (includes `ModularityTests`); `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED.
- **Pros / cons / limits:**
  - Same behaviour, less duplication; Discord text is byte-for-byte the same (the existing text tests pass unchanged).
  - Every main Java file is under 500 lines and the largest UI file is 316. Two test classes stay a little over 400 (`LifecycleTests` 447).
  - Not done:
    - `Dispatcher`'s send checks stay in the class (see step 2);
    - 28 test messages that differ on purpose are still written out;
    - the reorganised UI wasn't clicked through in a browser.
  - Found and not changed: `bot/docs/security-review.md` T6 names a test `AiHelpTests.anAnswerOutsideTheAllowedValuesIsIgnored_V_AI_03` that doesn't exist (it predates this refactor).
- **Status:** committed on `feature/capability-improvements`: step 1 `222a6e0`, step 2 `649e6f7`, step 3 `188f175`, step 4 `7857f9b`; docs `b7dce31`; merged into `main` and pushed. Open: click through the reorganised web UI once.

### W-68 · 2026-12-23 · Repositories with Spring Data JPA, DTO split, SQL-injection guard
- **Request:** "make sure … service separate, constant variable separate, method separate, business logic separate … repo separate, dto, entity, type, schema all properly separated"; the owner chose repositories plus the DTO split, then "use JPA instead of raw jdbc" and "make sure SQL injection is not allowed in any case in any query". A request to rebuild the web UI in Vue was started and then withdrawn ("stay web in react"); nothing from it was kept.
- **Situation:**
  - The schema (Flyway), the domain records and the web DTOs were already separate, but the DTOs were all in one 52-record file.
  - 23 service classes ran SQL through `JdbcClient` mixed in with their business logic.
  - Two statements built SQL text at run time: the policy update (column names from an allow-list) and the cluster scope.
- **Use case:** developers find data access in one place per table, services read as rules only, and no future change can open an SQL-injection path without failing the build.
- **Steps taken:**
  - `spring-boot-starter-data-jpa`, `spring.jpa.open-in-view: false`, `ddl-auto: validate` (Flyway still owns the schema).
  - **Part 1 (by hand, the pattern):** guild and audit. Four guild entities and repositories; `GuildService` keeps only the rules, with named limits (`MAX_RETENTION_DAYS`, `MAX_CONTENT_TTL_HOURS`, `MAX_LISTED_CHANNELS`) and one check each; the optimistic lock is one constant JPQL `update … where version = :expected`; `AuditLog.deleteForGuild` replaces guild code deleting audit rows.
  - **Parts 2–4** were done in parallel in separate worktrees, each from the part-1 pattern and checked with a full test run, then brought onto the branch and tested together after each merge:
    - part 2: inbox, web sessions, AI usage, and the DTO split;
    - part 3: enrollment, preferences, profile rules, server topics;
    - part 4: journal, decisions, clusters, outbox, dead letters.
  - Named constants replaced magic numbers where code was touched. Every user-facing and DM text is unchanged.
  - `SqlSafetyTests` (3 tests) was written first: it failed and listed the 21 files still using JDBC, then passed once all parts were in.
  - `bot/docs/security-review.md` T7 updated.
  - Two commits remove unused imports that the owner's IDE had already removed in the working copy.
- **Output:**
  - The main code has no `JdbcClient`.
  - 20 entities and 20 repositories, with 135 constant queries: 66 JPQL or derived, 69 native where PostgreSQL features are needed.
  - Largest main file: `AttentionEngine` at 458 lines.
- **Scenarios covered:** all 596 earlier behaviour tests pass unchanged, including the concurrency, chaos, fan-out, lifecycle, combined-DM and load tests. The dispatcher claim is still the same single atomic SQL statement (checked against the old code).
- **Verification:**
  - Clean build `./mvnw clean test` → **599 tests, 0 failures, 1 skipped**.
  - `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED.
  - Intermediate full runs after parts 2 and 3: 596, 0 failures, 1 skipped.
  - Not run on Discord.
- **Pros / cons / limits:** see chapter 06, "Spring Data JPA move".
  - Pros: clear layers, and SQL injection is closed structurally and checked by a test.
  - Cons: native SQL stays PostgreSQL-specific; a few more round-trips; JPA-session rules for future code.
- **Status:**
  - Committed on `feature/capability-improvements`: `61c095f`, `1365cd5`, `28a6ff7`, `6d4b8da`, `81aee3a`, `4d63e9d`, and `0a9e02a` (guard test and docs).
  - Merged into `main` and pushed.

### W-69 · 2026-12-23 · Duplication review and fixes
- **Request:** "review the code again for any duplication left", then "fix all of them including the test items".
- **Situation:** a scan of Java, TypeScript and Python for repeated 4–6 line blocks (blank lines, comments and imports ignored) found the leftovers listed below. The React app and the Python tools had none worth sharing.
  - `EventClusterRepository`: one column list ×6, the conversation filter ×4, the scope conditions ×2. These came from the JPA move's fixed query variants.
  - `DeliveryOutboxRepository`: the claim's `returning` part ×2.
  - 16 demo IDs plus channel names copied between `DemoMemberAccess` and `DemoWebEnvironment`.
  - The 5 AI settings read separately by `AdminCommands`, `AdminDashboardService` and `JdaDiscordDirectory`.
  - Tests: the sample outage sentence in 26 places (15 constants, 11 literals); the JSON-request boilerplate in 39 web-test requests.
- **Steps taken:**
  - Query parts became named constants joined inside the annotations. These are compile-time constants, so they're still fixed text and `SqlSafetyTests` still passes.
  - Added `guild.AiConfig`, which reads the settings once. `AiSetup.configured` was removed; its tests now test `AiConfig`.
  - Added `authorization.DemoIds`, which the web demo uses (`web` may depend on `authorization`; `ModularityTests` passes).
  - Tests: `TestMessages.OUTAGE`; `WebTestSupport.send(request, session, json)`, with `saveAs` now built on it.
- **Found while testing:** the first full run failed (31 failures, 5 errors). The `IN_CHANNEL` constant was a Java text block, and a text block strips its common leading whitespace, including the leading space before `and`. Joined after `:clusterId`, it produced `:clusterIdand`, so processing failed on the channel path. Both such pieces are now plain strings, and the rerun passed.
- **Output:** the repeat scan now finds only entity column declarations in main code. The test repeats left are each class's own `@Autowired` fields, kept on purpose so unrelated tests don't share a base class.
- **Verification:** clean build `./mvnw clean test` → **599 tests, 0 failures, 1 skipped**; no "Processing failed" in the log; `python3 bot/tools/check_contracts.py` → ALL CHECKS PASSED.
- **Pros / cons / limits:**
  - Pros: one place each for these values and query parts.
  - Cons: a query is now spread over a few constants, so you read the constants to see the full SQL. A shared constant must carry its own spaces at the join; don't use a text block for a piece that starts with a space.
- **Status:** committed `2351c08` (docs `b0b3ab6`) on `feature/capability-improvements`; merged into `main` and pushed.
