# 10. Product development and capability improvement roadmap

**Prepared:** 2026-12-22 | **Baseline:** main at `15dfd1fba61213fa5a81191a50fb01909afa602e` | **Scope:** external Attention Bot, Discord commands, web dashboard, intelligence, application data and notification behavior. **Status:** proposed improvements; not implemented by this document.

## 10.1 Purpose and scope

The current product already processes permitted Discord messages, evaluates opted-in members' personal rules, classifies events, correlates conversations, and sends personalized alerts, inbox items and digests. Its distinctive value is individual importance rather than popularity. The goal of the next phase is to make the existing product accurate, predictable, safe and useful in a wide variety of real communities, then extend intelligence only where evidence supports the improvement.

**In scope:** application permissions, rule evaluation, classification, context, event semantics, model integration, personalization, lifecycle, UX, data retention, delivery correctness and functional QA. **Out of scope:** hosting, cloud, containers, CI/CD, Kubernetes, Kafka, Redis, production infrastructure, deployment, server sizing and distributed-system migration. Keep the modular monolith; do not introduce additional components without an application requirement.

### Evidence baseline

- [Capabilities](02-capabilities.md), [architecture](04-how-it-works.md), [quality](05-quality-and-results.md), [risks](06-pros-cons-risks.md).
- The repository reported 347 automated tests (354 after DEV-01 and DEV-02, W-33), zero failures and one skipped (December 17); 220 documented manual scenarios, not all executed. Prior synthetic corpus: notification precision 90.2%, urgent recall 93.6%; fresh context holdout 11/14. These are reported measurements, not results reproduced by this document.
- December 22 work log: writer integration succeeded in four real OpenAI calls using synthetic content; Jev calls failed authentication (HTTP 401). The rules remain the decision baseline.
- Do not describe future features as implemented, claim 100% accuracy or equate synthetic performance with actual user outcomes.

## 10.2 Current capability inventory and direction

| Area | Built now | Gap / next direction |
|---|---|---|
| Source scope | Guild message create/edit/delete, selected channels or all with exclusions, replies, threads, forums; limited mode and Track this | Private-thread scope, event-source coverage, source policy changes, exact behavior of media/voice text and announcements |
| Authorization | Discord cached access, private-thread membership, recipient checks on candidate/send/inbox | Re-evaluate at the last possible moment; protect derived context; fail closed for unknowns; test category/role/member conflicts |
| Personalization | Explicit topics, keywords, event kinds, custom kinds, channel priorities, rules, delivery modes | Better compound rules, scoped exclusions and clear precedence; no inferred relationship profiles |
| Understanding | 14 built-in event types, cue phrases, urgency/actionability/confidence, contextual dampeners | Multi-label signals, temporal/entity extraction, multilingual/code-switching, intent and uncertainty |
| Incidents | Clusters, cross-posts, reply/thread context, three-person corroboration, resolution and reopening | Negated/question/future resolution, distinct incidents, conflicting reports, safe context, chronology |
| Ranking | Policy v2: 0.35R + 0.45max(U,A) + 0.20X; thresholds 0.85/0.65/0.45; explicit precedence | Evaluate calibration per event and persona; preserve deterministic controls, test exact boundaries |
| AI | Optional Jev decisions/meaning; Claude or ChatGPT drafts and summaries; limits and fallback | Restore Jev auth, test real accuracy, bound latency, validate answer and privacy, make status truthful |
| Delivery | Outbox for DMs, combined urgent messages, retries, cooldown, rate limits, digest and inbox | Final eligibility recheck, digest size/duplicate handling, overflow fairness, missed/stale notifications |
| Web and commands | Discord OAuth, admin/member UI and slash/context commands | Parity, permission changes, session revocation, understandable explanations and accessible workflows |
| Data | Encrypted journal, expiry, deletion, per-guild forget, opt-in | Session/cache invalidation; stale source scope; derived metadata and deletion boundaries |
| Native track | Separate architecture proposal | Not part of external bot development; formal handoff after validated pilot |

## 10.3 Priority rules and definition of done

P0 = privacy or wrong-recipient/correctness blocker; P1 = primary intelligence and delivery accuracy; P2 = meaningful product expansion after regression gates. The following identifiers are new product-backlog IDs, not existing P1–P70 audit numbers. Every item must have a linked test, expected outcome, before/after evidence and review. Findings are static-analysis hypotheses unless specifically identified as recorded behavior. No user-facing production claims until the test passes.

## 10.4 P0 — correctness and privacy first

| ID | Improvement / source | Development requirement | Acceptance criteria |
|---|---|---|---|
| DEV-01 | Last-moment authorization: Dispatcher.handle checks sendable before optional summary and companion assembly; DigestService builds entries before sending | Introduce common delivery eligibility evaluation; recheck source revision, deletion, guild active and DM policy, current selected/excluded scope, enrollment, current view/thread access, share policy, recipient preference/cancellation after enrichment and before send; deny unknown; do not promise atomicity with Discord | Revoke role, thread membership, channel scope, opt-in or share while summary is pending; zero new unauthorized previews, summaries, links or reasons; previously sent DMs cannot be recalled. QA R-SEC-01…08 |
| DEV-02 | MessageMapper.isPrivate identifies thread via parent privacy | Treat a private thread as private independent of parent; distinguish public thread under private parent, forum/media post, private thread and parent. Enforce both source-read policy and member eligibility | A private thread in public parent is not journaled when skip-private is enabled; members/managers receive only under permitted configuration; prove no processing/model transfer for excluded source. R-SEC-09…12 |
| DEV-03 | Context inheritance: AttentionEngine can append root text for corroboration; clustering may cross channels | Carry provenance for each derived signal; ensure recipient may see context source before using root text, matched keywords, summaries or explanations; do not let cross-post/corroboration leak hidden channel metadata. Restrict sharing to explicit allowed safe fields | Public reply to private-root/cross-post cannot reveal restricted words or origin; no false shared grant; no cross-guild context. R-SEC-13…15 |
| DEV-04 | Sharing deliberately permits limited information outside readable source | Document exactly which metadata may be shared; review whether even channel name/topic is appropriate; make no sharing default; audit authorized admin changes, forbid everyone, verify current role and applicable channel/thread scope; recheck Why/inbox after share revoked | One normal DM for already-authorized member; only approved summary for eligible role; no raw text/link/source ID, no access after revocation to new explanations, no share grants themselves to non-opted-in user. R-SEC-16…19 |
| DEV-05 | Session service signed cookie and cache, risk R12 | Revocable opaque sessions or equivalent server-side revocation; revoke logout/expiry; enforce membership and Manage Server per request; ensure invalid state and wrong user/guild cannot read or mutate another account; retain CSRF protections | logout/expired session cannot reuse old session; admin privilege removed during open web tab, request refused; guild/decision access isolated. R-SEC-20…22 |
| DEV-06 | AI redaction, admin consent, retention and cache | Treat content as untrusted; redact more PII/secrets conservatively before sending; never send excluded, deleted or expired content, disallowed private content, unconsented guilds; invalidate summary cache on deletion/expiry/guild purge; time-bound cache; minimize derived metadata; verify privacy disclosures and vendor/policy approval before consenting live data | Synthetic credentials, email, mention, plain typed handle, URLs with secrets and malicious instruction cases; no unsafe transfer, cached content gone after retention; rule-only functionality preserved. R-AI-01…08; legacy A-19 |
| DEV-07 | Credential handling and public policy | Confirm previously exposed test bot credential rotated by owner; do not store or print secrets, use synthetic test content and consenting test accounts; update public disclosures/permissions scope, external model transfer policy; no self-bots or user token monitoring | Owner verifies rotation without revealing secret; documented approval/consent for any wider testing. QA R-SEC-23. No feature can read servers without authorized bot access. |

## 10.5 P1 — intelligence, ranking and event lifecycle

| ID | Development requirement | Concrete behavior / acceptance |
|---|---|---|
| DEV-08 | Replace raw resolution phrase matching in ClusterService with resolution intent signal using negation, temporal context, questions, hypothetical and explicit confirmation | “Redis is fixed” closes only the correct incident; “not fixed”, “is it fixed?”, “will be fixed tomorrow”, “rollback failed”, quoted old resolutions leave it open. Reopen only with fresh evidence; R-CTX-01…09 |
| DEV-09 | Improve incident identity and state machine: root/source/entity/topic/time/thread/reply provenance; distinguish suspected, confirmed, ongoing, escalated, resolved, reopened; concurrent separate service outages | Redis and payment gateway outages in one channel not merged; repeat identical cross-post may merge within same guild only; different incidents with same template do not cancel one another. Respect edits/deletes and event chronology. R-CTX-10…15 |
| DEV-10 | Extract structured facts: event type(s), entity, component, affected audience, owner/assignee, action, deadline, time zone, evidence text span and confidence | “Meeting moved from 3 to 5” yields old vs new; “deadline Friday 5pm IST” preserves source and ambiguity; no fabricated timezone/date; direct request to A does not become urgent for bystander B. R-LANG-01…08 |
| DEV-11 | Expand taxonomy as opt-in extensions without breaking 14 original kinds: jobs/internships, opportunities, hackathons, scholarships, offers, maintenance, status updates, meeting changes/cancellations, incident update/resolution, moderation/urgent safety, PR review requests | Separate type from topic and intent; e.g. job posting category plus backend topic; support user-created kinds and exact rule fallback; do not send generic event alerts to everyone. R-LANG-09…18 |
| DEV-12 | Improve language coverage: Gujarati/Hindi/English code-switching, abbreviations, slang, emojis, typo variants, case/Unicode normalization, whole-word boundaries, wrapped code, copied logs, URLs, embedded text and quoted messages | Build human-labeled holdouts per language/context; no broad substring “api” inside unrelated words; code block or quoted historical outage does not become a real new emergency; unsupported input remains low confidence. R-LANG-19…28 |
| DEV-13 | Calibrate ranking with per-event thresholds only if holdout evidence improves precision/recall; retain global policy v2 initially. Explicit NEVER/IGNORE/muted wins, forced notify respects access, confidence/age/quiet hours/cooldown/cap/delivery mode apply by policy; exact decimal threshold behavior | Validate 0.449/0.450, 0.649/0.650, 0.849/0.850 in contract tests; test critical/forced exceptions and all four outcomes, no engagement-only bypass; record reason codes and policy version. R-RULE-01…08 |
| DEV-14 | Improve candidate/rule semantics: intentional AND across configured criteria, any/all phrases, user-readable scope, conflict detection and previews; validate unique names, invalid/duplicate inputs, all-vs-none selection; no arbitrary regex/person rules until policy and UX evaluated | Save preview, edit, cancel, expired drafts; signal explicit conflict instead of silent override; member sees same settings in web and Discord. Extend to negative phrases and rule priority only after spec approved. R-RULE-09…14 |
| DEV-15 | Improve feedback learning with explicit control: reason categories, correction of type/urgency, suggested preference changes, reversible apply, per-guild separation, no auto-inference of relationship profiles | “Not useful / too many / already knew / wrong classification” records correct feedback without modifying settings until Apply; undo/review visible changes; never learn from private chat without appropriate approval. R-RULE-15…18 |
| DEV-16 | Improve close calls: do not hold critical alerts behind an external model; keep deterministic result as fallback; settle uncertain decisions in a bounded independent application executor and avoid digest/DM duplicate during pending state | Slow/unavailable model does not delay unrelated critical messages; no downgrade of direct mentions/always/critical outside policy; no duplicate DM + same digest from unresolved close call. R-AI-09…13 |
| DEV-17 | Jev authentication and model evaluation: validate key privately, report configured vs authenticated/available vs degraded; real writer and decision job distinction; no automatic writer substitution into decision path | Invalid Jev → rules only; writer still drafts/summarizes; valid Jev evaluated against untouched holdout; compare rules-only and assisted, actual error rates and cost; display uncertainty. R-AI-14…18 |
| DEV-18 | Improve AI request governance at application level: per-server and global budgets, durable daily counts, bounded concurrent calls, per-feature timeout/cache, schema/provenance validation, safe summary | Stop at budget, restart does not reset daily policy; consent off → no call; same allowed source ideally one summary; long text and partial answers safely degrade; no instructions embedded in messages override rule/permission. R-AI-19…24 |

## 10.6 P1 — delivery, inbox and product workflows

| ID | Development requirement | Acceptance |
|---|---|---|
| DEV-19 | Recipient overflow fairness (CandidateEngine.CAP=200): process eligible recipients in bounded batches with explicit disposition instead of permanently dropping urgent recipients to inbox solely due to rank; preserve no-notify policy and Discord limitations | Functional boundary 199/200/201/250 controlled recipients (synthetic fixture, not spam on real Discord); every eligible decision accounted for, blocked users never eligible; metrics distinguish deferred, sent, suppressed, denied; no unsupported guarantee of instant fan-out. R-DEL-01…03 |
| DEV-20 | Digest and combined messages: length-aware composition/splitting, safe Markdown, original-item identity and per-item links, independent feedback, authorization to every item; common delivery bookkeeping, logical deduplication | 1, 8, 15, 16+ items; long AI summary and multi-line/emoji content; respect Discord message limit and rate gap; all visible items reachable in digest/inbox; no double send on retry where avoidable; no ping side effect. R-DEL-04…09 |
| DEV-21 | Align lifecycle for CREATE, EDIT, DELETE, BULK_DELETE, duplicates, out-of-order revisions; revalidate queued prior revision, if edited downgrade/cancel or escalate; avoid processing metadata-only rows as original text | Old content not sent once replaced/deleted; same duplicate revision gives one outcome; correction does not create second DM; critical escalation can issue Updated; distinguish no source text from genuine OTHER. R-DEL-10…15 |
| DEV-22 | Admin/member controls and preference changes: policy changes during pending alerts; pause/resume/forget; member leave/rejoin; DM closed/reopened; separate per-guild consent/modes and user settings | No new sounds/DMs upon pause, opt-out, no audience, removed channel; restore with explicit action. Verify P70 on real test account. R-DEL-16…20 |
| DEV-23 | Explainability: include matched rule, type, urgency, relevant scope, score breakdown, final reason, model usage and alternative disposition; no sensitive details to unauthorized account; clear distinction native ping vs bot notification | Every DM and visible inbox item explains why; user can understand why no DM (deferred, cooldown, confidence, quiet, native ping suppression); no hidden source disclosure. R-UI-01…05 |
| DEV-24 | Discord/web parity: same source of truth, per-guild identities; rule drafts, server topics, custom kinds, visibility controls, admin changes and conflicting edits; clearer setup/defaults and accessible status | Both surfaces preserve field changes; invalid selections rejected with useful reason; stale setting edit does not overwrite; role removal immediately denies admin action; keyboard-friendly web workflow. R-UI-06…12 |

## 10.7 P2 — capabilities to consider after correctness

| ID | Product candidate | Design decision / acceptance |
|---|---|---|
| DEV-25 | Unified cross-server personal inbox and digest | Only authorized installed servers with explicit opt-in, filter by server/category/event/priority/time; no cross-server hidden context or profile copying; uninstalled servers clearly unavailable |
| DEV-26 | Contextual follow-up and action list | Linked decisions, incident timeline, task/request owner, deadline and follow-up; source citations and visible evidence; distinguish inferred vs explicit; no automatic actions or invented deadlines |
| DEV-27 | Rich message signals | Evaluate text in embeds/attachment filenames/link metadata, Discord scheduled event create/update/cancel, forum tags, reactions, pins and voice text separately. Current gateway message handlers do not establish dedicated event subscriptions, audio processing or attachment intelligence. Require explicit policy and test before adding any source |
| DEV-28 | Smart notification timing and controls | Per-rule priority/pause/snooze, temporary interests, per-server digest, deadline reminder; always explain override; respect quiet mode; avoid auto-DMs without explicit preference |
| DEV-29 | Search and saved intelligence | Search permitted visible inbox with filters and retention, saved records referencing source only; revoked/deleted sources disappear; no search outside authorized guild scope |
| DEV-30 | Optional richer semantic matching | Compare candidate prefilter, embeddings or specialized classifiers to Jev/rules on labeled data; no storing user-message embeddings by default before retention, privacy and purpose review; keep explicit user rules authoritative |
| DEV-31 | Accessibility and explainable setup | Guided templates (developer, designer, moderator, founder, student), editable defaults and localization; opt-in never inferred; test keyboard/screen reader and clear errors |

## 10.8 Acceptance metrics (proposed targets, not claims)

| Measure | Definition | Gate |
|---|---|---|
| Unauthorized receipt | Wrong recipient / disclosure of raw text, derived sensitive reason, preview or link in DM/inbox/web | 0 in all applicable tests; any failure blocks pilot |
| Critical recall | Eligible, opted-in, configured critical scenarios delivered as appropriate, divided by labeled eligible critical scenarios | >=95% on independent labeled set; explicitly report suppressed by user policy |
| Notification precision | True actionable/desirable immediate alerts / all immediate alerts | >=90%; report separately per type and language |
| Non-critical false interruptions | Immediate alerts to users for whom message is non-actionable | <=10% of sent immediate alerts, by labeled set; no alerts on unrelated chatter without explicit override |
| Decision correctness | Correct final expected tier and reason per recipient/case | 100% deterministic golden contract; >=90% on independently labeled product set |
| Context resolution correctness | Correct state on positive/negative/ambiguous/temporal updates | 100% on safety regression; report separately broader accuracy |
| Duplicate delivery | Unwanted repeat alert for same logical event/revision (intentional escalation excluded) | 0 in controlled cases; report retry limitations |
| Explainable decisions | Visible items that explain source, matching rule and outcome without leaking data | 100% |
| UI parity | Equivalent preferences and behavior between web and Discord | All supported fields and user flows pass |
| AI fail-safe | Invalid key/timeout/rate limit/malformed response/no consent still yields baseline safe outcome | All failure cases; AI never grants access |
| Coverage | Manual matrix and regression coverage | All applicable P0/P1 cases attempted, failures tracked; skipped/blocked not counted as passes |

Accuracy method: freeze policy/version, label expected per user without looking at engine output, include positive/negative pairs and multi-user situations, use per-event/locale confusion matrix, explain ambiguous labels, keep golden holdout distinct from tuning and report sample size. Do not change labels to fit implementation. Use exact target vs expected current behavior in QA chapter.

## 10.9 Delivery sequence (application development only)

1. **A — Authorization and privacy:** DEV-01…07. First reproduce each finding and add regression tests, then fix; permission matrix and synthetic secrets must pass.
2. **B — Event lifecycle and understanding:** DEV-08…15. Build clear entity/state model, preserve deterministic policy, compare held-out accuracy before/after.
3. **C — Model and delivery:** DEV-16…22. Confirm Jev, prevent writer delays from blocking decisions, verify all delivery outcomes and fairness.
4. **D — User experience:** DEV-23…24. Test every command and web workflow per role and server; explanation and feedback parity.
5. **E — Capability expansion:** DEV-25…31 only after gating A–D, with separately approved specifications and new label sets.

Human test entry and evidence: [Chapter 11 — Manual testing and recipient validation](11-manual-functional-testing.md). Existing functional scenarios remain authoritative for implemented behavior unless a newer test demonstrates a conflict. Every finding has to be reproduced before calling it a confirmed defect.

## 10.10 Boundaries and open decisions

No feature can passively monitor servers that have not authorized the external bot, no impersonation or self-bots, and no new private data source without explicit policy and consent. No native Discord integration is implemented by this roadmap. Person rules, regex, automatic reminders, scheduled-event support, new classifications, retention for derived data and broader adaptive learning need explicit product decisions. This document deliberately excludes infrastructure/deployment work, and does not declare the current code production ready.

## 10.11 Implementation register — 2026-12-22
Branch: `feature/capability-improvements`. All 31 IDs remain subject to the original acceptance criteria; a code change does not close a DEV item.

| ID | Implementation status | Verification / remaining work |
|---|---|---|
| DEV-01 | Partial implementation, merged to `main` (`feb4c8d`) | Contract checker passed; full suite 354 passing, regressions shown to fail without the fix (W-33). Remaining preference/rule re-evaluation, bot visibility, gateway freshness, digest resolution and complete permission-race matrix. |
| DEV-02 | Merged to `main` (`1e9ac48`) | Four mapper/policy tests pass in the full suite (W-33); live case S-19 and the permission matrix outstanding. |
| DEV-03 | Merged to `main` (`75fe82d`) | Conversation context (root text, topics, reporters) limited to the message's own place; 2 tests failed first, 356 passing (W-34). Cross-guild already isolated. Open: resolution still shared across a cross-post (DEV-08/09); live I-13 and R-SEC-13…15. |
| DEV-04 | Merged to `main` (`7de0107`) | Shared alerts name only kind, channel, server and matching topics/followed kinds; Why? re-checks the share; private threads not shared; 7 tests, 363 passing (W-35). Open: live X-04/X-08/X-09, R-SEC-16…19. |
| DEV-05 | Merged to `main` (`9a1caeb`) | Server-side sessions (random cookie token, hashed in `web_session`, V10): sign-out and expiry revoke every copy; per-request membership/Manage Server, notification isolation and OAuth state pinned by tests; 7 tests, 370 passing (W-36). Open: live W-22/W-23, R-SEC-20…22; no sign-out-everywhere button. |
| DEV-06 | Merged to `main` (`70a6bc4`) | Wider redaction (handles, links to host, tokens, keys, phones; dates kept); summary cache bound to the server's text retention and dropped on delete/purge; AI off stops cached summaries too; 6 tests, 376 passing (W-37). Open: live A-23/A-24, R-AI-01…08; vendor terms (R7). |
| DEV-07 | **Blocked on the owner** (audit merged to `main`, `a1bde11`) | No secret-handling bug found; guards added (3 tests, 379 passing); policy checklist and test rules updated (W-38). Open, owner only: reset the bot token — still the exposed one on 2026-12-22 (R10); vendor terms (R7); consenting accounts and servers recorded. |
| DEV-08 | Merged to `main` (`e4a60f4`) | Resolution needs a plain present statement (negation, questions, hedges/plans, quotes and still-broken evidence excluded); reopening needs a new incident report; 28 tests, 407 passing (W-39). Open: live I-14/I-15, R-CTX-01…09; non-English wording. |
| DEV-09 | Merged to `main` (`5753ea0`) | Incidents told apart by the names they mention (V11); denials don't confirm; edits and older caught-up reports don't reopen; 7 tests, 414 passing (W-40). Not done: explicit suspected/confirmed/reopened states; cross-post state still shared. Found P71. |
| DEV-10 | Merged to `main` (`076ab9f`) | Key facts as written (deadline, when, moved old → new, postponed, cancelled, explicit owner and action item; missing day/am-pm/time zone noted) in DMs and Why?, never in shared alerts; R-LANG-04/08 pinned; 19 tests, 433 passing (W-41). Not done: storage/reminders, digest, non-English. |
| DEV-11 | Merged to `main` (`9ddc9ba`) | 12 ready-made, opt-in kinds added in one click (Discord and web) as members' own kinds; 14 built-in kinds unchanged; security training no longer a security alert (R-LANG-16); 6 tests, 439 passing (W-42). Not done: new built-in classifier types. |
| DEV-12 | Merged to `main` (`4cf1e7b`) | Unicode normalisation; links, code samples and quotes ignored when the message has its own words; romanised Hindi/Gujarati phrases and typos; "still down" (P71 fixed); 18 tests, 457 passing from a clean build (W-43). Not done: native scripts, native review, fuzzy typos. Also fixed P72. |
| DEV-13 | Done, merged to `main` (`3b27553`) | Edges and exceptions pinned: 12 new contract cases (51 total, Java + Python) and a mute/ignore-vs-always guard; no bug found; policy v2 kept (no evidence for per-kind thresholds) (W-44). |
| DEV-14 | Merged to `main` (`917d5fa`) | Identical rules refused; conflicts (never vs notify/important, mute, ignored channel, always keyword) shown as warnings on draft and save in Discord and web; AND/any-all/validation/drafts/save-time access already in place and pinned; 4 tests, 474 passing (W-45). Not done: negative phrases, rule priority (need an approved spec). |
| DEV-15 | Merged to `main` (`d578a96`) | "Wrong kind or urgency" reason (recorded, changes nothing); exact one-click Undo of an applied suggestion in Discord and web (V12); 3 tests, 477 passing (W-46). Web undo covered by build and live case only. |
| DEV-16 | Merged to `main` (`9118b8a`) | Critical alerts never held for Jev; close calls settled on bounded workers (busy → rules' outcome); held items out of the digest for 2 min, then rules' fallback; no DM after a digest; closes R18; 5 tests, 482 passing (W-47). |
| DEV-17 | Implemented (not yet committed) | Private key checks (startup + 6 h): working / key rejected / unreachable in log, `/admin status`, web admin; a rejected key is not used (rules alone / no writer features); writer never stands in for Jev; real keys checked: Jev rejected, ChatGPT working; 7 tests, 489 passing (W-48). R-AI-18 BLOCKED until a working Jev key. |
| DEV-18–DEV-31 | Pending | See individual requirements above. |
