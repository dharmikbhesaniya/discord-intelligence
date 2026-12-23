# 5. Quality and results

> **Test class names (2026-12-23 refactor):** `WebDashboardTests` is now `WebMemberSettingsTests`, `WebMemberInboxTests`, `WebSessionTests` and `WebAdminTests`; `AiHelpTests` is now `AiMatchingTests`, `AiCloseCallTests` and `AiSummaryTests`. Test method names are unchanged, so older entries below can be found by method name.

All numbers are from real runs. The date of each measurement is given.

## 5.1 Automated tests (2026-12-17)

- **599 tests, 0 failures, 1 skipped** (2026-12-23, after the move to Spring Data JPA and the SQL-injection guard `SqlSafetyTests`, clean build; 596 after the age-restricted opt-in; 593 after the mention-DM setting; 590 after DEV-31; 586 after DEV-30; 584 after DEV-29; 579 after DEV-28; 572 after DEV-27; 560 after DEV-26; 552 after DEV-25; 546 after DEV-24; 545 after DEV-23; 518 after DEV-22; 514 after DEV-21; 509 after DEV-20; 500 after DEV-19; 493 after DEV-18; 489 after DEV-17; 482 after DEV-16; 477 after DEV-15; 474 after DEV-14; 470 after DEV-13; 457 after DEV-12; 439 after DEV-11, 433 after DEV-10, 414 after DEV-09, 407 after DEV-08, 379 after DEV-07, 376 after DEV-06, 370 after DEV-05, 363 after DEV-04, 356 after DEV-03, 354 after DEV-01 and DEV-02, 347 before). The skipped one compares against the real TypeSafe Jev model and needs an API key. The newest is `EnrollmentServiceTests.refusedDmsComeBackAfterResumeOrSetup_P70` (bug P70). (Earlier runs: 346 after the P69 review; 339 before the final review fixes on 2026-12-17; 307, 289, 283 and 276 on 2026-12-16, 273 on 2026-12-14, 269 on 2026-12-11.)
- **AI roles (P69):** Jev decides, Claude or ChatGPT writes. New or reworked tests: `AiHelpTests` (19, pipeline with a scripted Jev and writer: consent, second opinion, meaning match and its limits, one Jev call per message, no call for short or caught-up messages, redacted labels, five close-call cases, drafts, summaries, ChatGPT as writer, an AI outage), `CloseCallTableTests` (5), `JevModelTests` (10, against a local fake Jev: only the needed questions, yes/no answers, partial answers, close calls, tokens), `OpenAiGatewayTests` (5, against a local fake OpenAI server: request shape, tokens, cut-off/refused/empty answers, HTTP errors, timeout), `ModelGateTests` (5, daily ceilings, token counts, a used-up ceiling never sticks the breaker, unexpected errors never escape), `ModelPropertiesTests` (5), `WriterAnswerTests` (4), `CloseCallExplanationTests` (2), `AiNoticeTests` (1). `AiHelpTests` has 20 and `OpenAiGatewayTests` 7 after the review (a stalled answer body times out; a bad base URL is "unavailable", not a crash; a meaning match is credited to Jev in **Why?**). No test calls a real service. **Accuracy, latency and cost with real Jev, Claude or ChatGPT are not measured yet** (no keys).
- **AI help (P68, as first built; reworked in P69 above):** 18 new tests: 7 answer-checking tests and 11 pipeline tests with a scripted Claude: consent, second opinion, invalid answers, meaning match (and its confidence and access limits), AI rule drafts and their fallback, summaries (cleaned, written once, never for shared alerts), and an AI outage. No test calls the real service. **Accuracy with real Claude is not measured yet** (needs a key; see §5.3).
- **Database:** the tests run on a real PostgreSQL database (Testcontainers). Only Discord is replaced, at the edges.
- **Mutation-checked:** key safety controls were checked by deliberately breaking them and confirming that a test fails. Examples: the urgent-only rule for shared alerts, combining queued DMs, access re-checks, encryption. AI (2026-12-17, P69): accepting meaning answers below 0.8, sending caught-up messages to Jev, sending unredacted labels, and letting a close call move a mention down each make a test fail. AI (2026-12-16): removing the admin-consent check, ignoring meaning matches, or not checking AI-drafted topics each makes a test fail. Removing the "no summary for shared alerts" guard does not: the shared-alert DM has no place for a summary, so the guard only saves a call.
- **Contract checker:** passes (schemas, policy, 51 golden decision cases reproduced in Python, 1,000-message corpus).
- **Promtool:** validates the Prometheus config and the 8 alert rules, and unit-tests the bot-down alert (2026-12-16, management port 8081).
- **Web (2026-12-16):** the committed website bundle is byte-identical to a fresh build of `bot/web-ui`; `npm audit` finds 0 vulnerabilities (runtime and build dependencies).
- **Packaged-app smoke test (2026-12-16, demo mode):** website 200 on the main port, metrics **404** there; health UP and 17 bot metric series on the management port; sign-in without the security header 403; admin page as a member 403; change without the header 403; member inbox 2 items; sign-out 204. Starting with dev sign-in on and Discord enabled exits with the guard's message.

## 5.2 Coverage of the plan

| Plan item | Result |
|---|---|
| Application flows F1–F16 | 16/16 implemented and tested |
| Validation checks (76) | **74 implemented and tested**; 2 deliberately deferred (regex rules, person rules) |
| Acceptance gates 1–10 | 10/10 |
| Review findings P1–P69 | all addressed (the few product decisions still open, and the AI checks that need real keys, are listed in [chapter 6](06-pros-cons-risks.md)) |

Item-by-item evidence: [implementation audit](../plan/implementation-audit.md).

## 5.3 Accuracy (synthetic data; updated 2026-12-16)

| Measure | Result |
|---|---|
| Kind of message, held-out golden set (40) | 38/40 correct |
| Topics, held-out | 38/40 |
| Urgency, held-out | **33/40** (31/40 on 2026-12-06) |
| Actionability, held-out | 33/40 |
| Development set (106) | 100 % / 100 % / **82 %** / 95 % (urgency 80 % on 2026-12-06) |
| Challenge set, tune (26 tricky phrasings) | **26/26** (18/26 before the context rules) |
| Challenge set, holdout (20), first measurement after tuning | **15/20** (7/20 before); 20/20 after the fixes it then guided, so no longer a clean measure |
| Challenge set, fresh holdout2 (14, written later) | **11/14**: the honest estimate for new phrasings |
| Need-to-know reached (1,000-message corpus) | **94.5 %** |
| Push precision vs a keyword bot | **0.902 vs 0.515** |
| Urgent recall vs a keyword bot | **0.936 vs 0.795** |
| Messages worth a push | 4.5 % |
| Messages shown to someone who can't see the channel | **0** |

**Caveat:** the corpus is synthetic. Real conversations are messier, so accuracy should be re-measured on a real server.

**Corpus after the context rules (2026-12-16):** reach 94.5 %, gate precision 0.902 and urgent recall 0.936, all unchanged. Pushes after throttling are 34/35 correct (35/36 before): the synthetic corpus reuses identical template text across channels within an hour (20 such pairs), which the bot now treats as one cross-posted event.

**Remaining misses on holdout2** (not tuned against):
- an impersonation scam rated MEDIUM instead of HIGH;
- a thank-you for fixing yesterday's outage rated MEDIUM instead of LOW;
- *"ignore this, testing the bot: production database is down"* rated HIGH.

## 5.4 Performance (laptop, 10 CPUs, PostgreSQL in Docker)

| Measure | Result | Target |
|---|---|---|
| Decision time p95 (100 messages/s) | **5 ms** (p99 58 ms) | ≤ 100 ms |
| First DM to a member | **≤ 328 ms** | ≤ 2 s |
| Sustained load | 100 messages/s, backlog ≤ 1 | 100/s |
| 3× burst | 300 messages/s, backlog ≤ 1, drained in 205 ms | bounded |
| 1-hour soak | 363,000 messages; heap flat (avg 64 → 65 MiB); nothing lost | stable |
| Fan-out | 190 members DM'd in 6.5 s (set by the 30/s limit) | — |
| Incident storm (P59) | worst item wait **12.2 s** (was 67 s); 393 items in 236 DMs | — |

Details: [benchmark report](../../bot/docs/benchmark-report.md).

## 5.5 Live results on Discord (2026-12-07)

| Check | Result |
|---|---|
| Bot online, commands registered | ✅ 4 commands (`/admin`, `/attention`, *Track this*, *Alert me like this*) |
| Message in an included channel | DM in **2.7 s** (first DM, includes opening the DM channel); decision in 38 ms |
| Message in a channel never selected (all-channels mode) | DM in **1.2 s**; decision in 24 ms |
| Reverse direction (the other account) | DM in **1.8 s** |
| Own message | correctly **not** notified |
| Message in a channel outside the scope | correctly ignored |
| Errors / warnings in logs | none |
| Prometheus | scraping; 8 rules loaded; none firing |

Not yet run live, waiting on the tester: the button tests (Why, Not useful → Apply), the 310 manual scenarios (including the AI cases A-01…A-29), own rules, server topics and sharing.

## 5.6 Security checks (2026-12-06)

- Software bill of materials (SBOM): 99 components. Vulnerability scan (OSV): **no known vulnerabilities**.
- Licences: mostly Apache-2.0. One LGPL-2.1 library (trove4j, used by JDA) is fine for running as a service.
- Container: distroless, non-root (uid 65532), no shell.


## 5.7 Forward-looking functional test coverage (2026-12-22)

See [Chapter 11](11-manual-functional-testing.md) for 463 planned case specifications, including retained baseline cases, new multi-user/source/regression coverage and future acceptance criteria. These are not executed test counts. No new performance or accuracy metrics were measured in this documentation update.

## DEV-01 verification — 2026-12-22
Contract checker passed: 6 schemas, 39 decision cases, 40 understanding cases, 1,000 corpus rows. Three new Java regression methods were authored (permission revoked during AI summary, Quiet mode changed during AI summary, guild DMs disabled for digest) but not executed. `./mvnw test` stopped before compilation: Maven 3.10.2 distribution download failed; Docker/PostgreSQL were also unavailable locally. No fresh Java pass count, live Discord result, latency or accuracy claim at the time.

**Verified (2026-12-22, review W-33):** full `./mvnw test` → 354 tests, 0 failures, 1 skipped (the real-Jev comparison); with the fixes temporarily removed, the three DEV-01 regression tests fail; load test unchanged against `main` on the same machine (first DM p95 352 vs 330 ms, all 190 fan-out DMs sent). Not yet tried on a live Discord server.

## DEV-02 verification — 2026-12-22
Four Java regression methods authored: private thread/public parent; public thread/public parent; public thread/restricted parent; all-channel skip-private versus allow-private policy. Contract checks repeated: 6 schemas, 39 decision cases, 40 understanding cases, 1,000 corpus rows, ALL CHECKS PASSED. Maven download failed again before Java compilation; no Java or live result. Total new DEV-01 and DEV-02 Java regression methods: seven, unexecuted at the time; all seven pass in the review run above (W-33).

## DEV-03 verification — 2026-12-22
Two new tests in `ConversationContextTests` failed first: `privateRootWordsNeverReachAPublicConfirmation_DEV03` (a reason *keyword “design review”* taken from the private first report) and `privateRepliesDontConfirmAPublicCopy_DEV03` (two public replies were confirmed because a private reply counted). Both pass after the fix, with the 6 existing conversation tests (replies, threads, cross-posts, crowd confirmation). Full `./mvnw test`: **356 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried on a live server (case I-13).

## DEV-04 verification — 2026-12-22
Failed first: `sharedDmNeverNamesWordsFromTheHiddenMessage_DEV04` (the DM said *keyword “checkout”*), `whyStopsExplainingASharedAlertOnceSharingIsRemoved_DEV04`, `privateThreadsInASharedChannelAreNotShared_DEV04` (`AlertSharingTests`), `sharedExplanationNamesNoWordsFromTheHiddenMessage_DEV04` (`SharedExplanationTests`); and `notUsefulOnASharedAlertNeverSuggestsAHiddenKeyword_DEV04`, shown failing with its filter switched off. Guards that pass before and after: `publicThreadsInASharedChannelAreShared_DEV04`, `normalExplanationsAreUnchanged`. Full `./mvnw test`: **363 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `check_contracts.py`: ALL CHECKS PASSED. Not tried live (X-08, X-09, X-04).

## DEV-05 verification — 2026-12-22
Failed first: `signingOutRevokesACopiedSessionCookie_DEV05` (the copied cookie still returned 200 after sign-out), `theSessionCookieCarriesNoIdentity_DEV05` (the cookie read `200002|…|1798565635.…`), `anExpiredSessionIsRefused_DEV05` (no server-side session to expire). New with the fix: `expiredSessionsAreCleanedUp_DEV05`. Guards that pass before and after: `anAdminWhoLosesManageServerMidSessionIsRefused_DEV05` (403, nothing written), `anotherMembersNotificationIsNotFound_DEV05` (404, no feedback row), `aForgedOAuthStateCreatesNoSession_DEV05`. Full `./mvnw test`: **370 tests, 0 failures, 1 skipped**; `ModularityTests` and `DevLoginGuardTests` pass; `check_contracts.py`: ALL CHECKS PASSED. Not tried in a live browser (W-22, W-23).

## DEV-06 verification — 2026-12-22
Failed first: `redactionAlsoRemovesHandlesLinksTokensKeysAndPhones_DEV06` (`ModelSafetyTests`: handles, link password and tokens, `sk_live_`, `github_pat_`, `AIza`, bearer, `client_secret`, phone and private key all passed through), plus the three cache tests in `AiHelpTests` (deleted message, purged server, retention 0). A guard in the redaction test caught a first version that turned the date `2026-12-24 14` into `[number]`; the phone pattern was tightened. The cache tests were first written without a scripted summary answer, so they didn't exercise the cache; corrected, then re-proven by switching the fix off: exactly those three failed, the reuse and AI-off guards passed. Full `./mvnw test`: **376 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `check_contracts.py`: ALL CHECKS PASSED. Not tried with a real AI service in this change (A-23, A-24).

## DEV-07 verification — 2026-12-22
Secret-handling audit: full git history scanned for 10 secret shapes (bot tokens, OpenAI/Anthropic/Stripe-style/GitHub/AWS/Google keys, webhook URLs, private keys, `.env` assignments), printing only file and commit: 3 hits, all harmless (two synthetic test values from DEV-06, one Google Research URL). Settings objects for the Discord token, OAuth client secret, content key and AI keys all mask their secrets. New guard tests (pass): `SecurityPropertiesTests` (key never printed; a bad key fails startup without echoing it), `LogHygieneTests.noEndpointThatCouldPrintSecretsIsExposed_DEV07`. My first `SecurityPropertiesTests` version claimed a leak; it was wrong (the class already masks the key) and was corrected. Token check by SHA-256 comparison (no value printed): the token in `bot/.env` is the one pasted in chat — **not reset**. Full `./mvnw test`: **379 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED.

## DEV-08 verification — 2026-12-22
New `ResolutionTests` (9 phrases that resolve, 18 that don't, from chapter 11's R-CTX-01…09 plus variants): before the fix 14 of the "don't" phrases resolved and "no longer down, all good" didn't. `ConversationContextTests`: `notFixedLeavesTheIncidentOpen_DEV08` (was closed and the pending DM cancelled) and `chatterAfterAResolutionDoesntReopenIt_DEV08` ("thanks team" reopened it as ESCALATED; "down again, 500 errors" must still reopen) failed first, pass now. A review found my first hedge list included "to", which would have blocked "we had to restart, now resolved"; removed and pinned with a case. Full `./mvnw test`: **407 tests, 0 failures, 1 skipped** (golden, challenge, corpus and demo tests unchanged); `check_contracts.py`: ALL CHECKS PASSED. Not tried live (I-14, I-15).

## DEV-09 verification — 2026-12-22
Failed first in `ConversationContextTests`: `twoOutagesInOneChannelStaySeparate_DEV09`, `templatedOutagesForDifferentServicesStaySeparate_DEV09`, `denialsDontConfirmASuspectedIncident_DEV09`, `anEditAfterTheFixDoesntReopen_DEV09`, `anOlderReportCaughtUpAfterTheFixDoesntReopen_DEV09`. Guards: `aFollowUpAboutTheSameOutageStillJoins_DEV09`, `oneReplierCountsOnce_DEV09`. Mutation check: switching off name matching, the edit/chronology rule and denials made exactly those 5 fail. While writing the guard I found the classifier reads "redis still down, checkout errors climbing" as OTHER (urgency 0.45), not an incident — recorded as open finding P71, not changed here. Full `./mvnw test`: **414 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried live (I-16, I-17).

## DEV-10 verification — 2026-12-23
`FactExtractorTests` (R-LANG-01, 02, 03, 05, 06, a cancellation, 6 messages from which nothing may be invented, no pings) and `DmComposerTests.aDmShowsTheKeyFacts_DEV10` failed first against an empty extractor; the guards (nothing invented, no facts in shared alerts) passed throughout. `AlertSharingTests.whyShowsKeyFactsOnlyToMembersWhoCanOpenTheMessage_DEV10` failed first, passes now. Guards for behaviour that already worked: `DemoScriptTests.aRequestToSomeoneElseDoesntInterruptBystanders_R_LANG_04` (bystander: DIGEST; the person asked: SUPPRESS, Discord pinged them) and `PastReportTests` (R-LANG-08). Full `./mvnw test`: **433 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried live (U-47, F-15).

## DEV-11 verification — 2026-12-23
Failed first: `CustomKindsTests.readyMadeKindsAreValid_DEV11`, `aReadyMadeKindReachesOnlyTheMembersWhoAddedIt_DEV11` (R-LANG-09, 13, 18: job post, scholarship, discount reach only the member who added the kind; another member gets nothing), `AttentionCommandsTests.eventsViewOffersReadyMadeKinds_DEV11` (plus the existing view test updated for the new menu), `WebDashboardTests.memberAddsAReadyMadeKind_DEV11` (adding twice is refused), `PastReportTests.aSecurityWorkshopIsNotAnAlert_R_LANG_16` (was SECURITY_ALERT, urgency 0.70; a real phishing warning stays an alert). Understanding accuracy before and after: golden type 38/40, development 106/106 type, challenge 26/26, 20/20, 11/14 — unchanged. Web build (`npm run build`, with type check) OK. Full `./mvnw test`: **439 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried live (U-48, W-24).

## DEV-12 verification — 2026-12-23
New `LanguageCoverageTests` (R-LANG-19…28 and P71; 18 cases). Failed first: Gujarati "down chhe", full-width "ｐｒｏｄｕｃｔｉｏｎ ｉｓ ｄｏｗｎ", "prod databse dwn", both "redis still down…" (P71), Hindi past "kal outage hua tha…" (was a critical incident), the unit-test code block (was critical) and a bare status-page link (was an incident). Two of my first cases passed for the wrong reason (other incident words in the text) and were tightened. Guards: Hindi "API abhi down hai…", "SEV-1 🔴", a real stack trace, a message that is only a code block, Gujarati negation, a quoted old outage, chatter with typos, an empty message, whole-word "api" (R-LANG-23), French stays low confidence (R-LANG-28). Understanding accuracy unchanged: golden type 38/40; development 106/106; challenge 26/26, 20/20, 11/14. Corpus: identical to `main` run at the same time (reached 499/528; push precision 34/35) — this push figure varies with the time of day the test runs (quiet hours in the fixture), 34/35 or 37/38 on `main` too. **Clean build** (`./mvnw clean test`): **457 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. The clean build also revealed P72 (see below), fixed in the same change.

## DEV-13 verification — 2026-12-23
12 new contract cases (D040…D051) written by hand from the policy before running: all pass in Java and Python, so the decision table already matched the policy at every edge — no bug found. Mutation check (inbox `>`, rounding `DOWN`): 14 cases fail, including the new D041 and D044. New guard `muteAndIgnoreBeatAnAlwaysKeywordUntilBothAreRemoved_DEV13`. Clean build `./mvnw clean test`: **470 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED (51 decision cases). R-RULE-01 is harness-assisted (scores can't be set by hand in Discord); R-RULE-02…08 have live equivalents (U-15, U-31, U-55, U-56, U-70, U-71, L-06, L-08).

## DEV-14 verification — 2026-12-23
Failed first: `CustomRulesTests.anIdenticalRuleIsRefused_DEV14` (the same rule was stored twice), `conflictsAreExplainedNotSilent_DEV14` (never vs notify, mute, ignored channel, always keyword; no warning for rules that share nothing or for a watched topic), `WebDashboardTests.ruleConflictsAreShownAndDuplicatesRefused_DEV14` (no `warnings` in the response). Guard: `everyPartMustMatch_DEV14` (R-RULE-09). Already true and unchanged: any/all words (R-RULE-10), validation and limits (R-RULE-11), drafts that expire and save nothing until Save (R-RULE-12, R-15), channel access checked at save (R-RULE-13). Web build OK. Clean build `./mvnw clean test`: **474 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried live (R-16, W-25).

## DEV-15 verification — 2026-12-23
Failed first (`LifecycleTests`): `wrongKindOrUrgencyIsRecordedAndChangesNothing_DEV15` (no such reason), `anAppliedSuggestionCanBeUndone_DEV15` (mute undone exactly once; a keyword changed meanwhile survives; audit row), `limitAndKindSuggestionsUndoToo_DEV15` (hourly limit restored; the important-channel suggestion undone to the exact earlier profile). My first version of the last test assumed the wrong suggestion and was corrected to compare the whole profile. The web undo endpoint and both Undo buttons are covered by the build only: the web test setup has no Discord access check that lets an inbox item count as visible (live W-26). Already in place: per-member feedback (R-RULE-15), signed owner-only buttons and buttons gone after forget, one row per decision with the latest verdict (R-RULE-18). Clean build `./mvnw clean test`: **477 tests, 0 failures, 1 skipped**; web build OK; `check_contracts.py`: ALL CHECKS PASSED.

## DEV-16 verification — 2026-12-23
Failed first: `CloseCallTableTests.aCriticalAlertIsNeverACloseCall_DEV16` (an outage at 0.828 was a close call), `AiHelpTests.aHeldItemIsNotInTheDigestWhileJevIsAsked_DEV16`, `aHeldItemNobodySettledFallsBackToTheDigest_DEV16`, `aLateSettleAfterTheDigestChangesNothing_DEV16` (a late "now" turned a digested item into a DM). New `CloseCallWorkerTests.aSlowJevDoesntHoldUpOtherMessages_DEV16`: with Jev blocked, two posts return at once, the outage is decided IMMEDIATE, and the held item settles to a DM once Jev answers; with the workers switched off (inline, the old behaviour) the same test fails after waiting ~10 s. Existing close-call tests unchanged. Clean build `./mvnw clean test`: **482 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. Not tried with real Jev (A-25).

## DEV-17 verification — 2026-12-23
New tests (written before the classes existed, so they first failed to compile; proven by mutation — with a rejected key treated as usable, both `AiHealthTests.aRejectedJevKeyMeansRulesOnlyWhileAWorkingWriterStaysOn_DEV17` and `AiHelpTests.aRejectedJevKeyStopsJevCallsButNotTheWriter_DEV17` fail): `AiHealthTests` (3), `JevModelTests.checkTellsARejectedKeyFromAWorkingOne_DEV17` (fake Jev 200/401/503), `OpenAiGatewayTests.checkTellsARejectedKeyFromAWorkingOne_DEV17` (fake OpenAI 200/401, nothing listening), `AiHelpTests…_DEV17` (R-AI-14: no Jev calls, summaries still work), `AdminCommandsTests.statusShowsWhetherTheAiServicesWork_DEV17`. **Real keys (2026-12-23, temporary test, no key printed):** Jev → *key rejected (HTTP 401)*, ChatGPT → *working*. `ModularityTests` pass; web build OK. Clean build `./mvnw clean test`: **489 tests, 0 failures, 1 skipped**; `check_contracts.py`: ALL CHECKS PASSED. R-AI-18 (accuracy with a working Jev) stays BLOCKED until Jev accepts the key.

## DEV-18 verification — 2026-12-23
New tests: `ModelGateTests.oneServerCanUseAtMostItsShareOfADailyLimit_DEV18` (limit 4, share 0.5: server 1 gets 2 calls then `SERVER_DAILY_LIMIT`, server 2 gets 2, server 3 gets `DAILY_LIMIT`), `ModelGateTests.callsBeyondTheConcurrencyLimitAreSkippedNotQueued_DEV18` (1 at once: the second call is `BUSY` while the first is running, and costs no daily unit), `DailyUsageTests.aRestartKeepsTheDaysCount_DEV18` (two gates sharing the database stand in for a restart; limit 1, so the second call is refused), and `AiHelpTests.summariesGetTheirOwnTimeout_DEV18` (6 s). The two gate tests first failed (a third call and a parallel call both went through). The other two were proven by mutation: with in-memory counting the restart test fails, and with the old timeout the summary test fails (`3S`). Clean build: **493 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not measured: live R-AI-19…24 (A-27, A-28).

## DEV-19 verification — 2026-12-23
`FanOutBatchTests.membersPastTheFirst200GetTheAlertInALaterBatchNotOnlyInTheInbox_DEV19` (250 synthetic members, one muted, one blocked) first failed: only 200 of the 248 eligible members got a DM decision. It now passes: 248 `IMMEDIATE`, none `CANDIDATE_OVERFLOW`, members 201–248 in batch 2, 200 DMs ready at once and 48 due 50–70 s later. A mutation that sends every batch at once makes it fail. `CandidateEngineTests.everyoneUpToTheCeilingIsKeptInBatchesOf200_DEV19` runs 199, 200, 201, 250, 1000 and 1001 members (it replaces the old 200-cap test). `SharedExplanationTests.aLaterBatchIsExplained_DEV19` checks the **Why?** text. Clean build: **500 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not measured: real send times for 1000 members (the 190-member benchmark of 2026-12-06 is unchanged: all sent in 6.5 s), and no real-Discord fan-out (it would spam real accounts).

## DEV-20 verification — 2026-12-23
The test fake now refuses DMs over 2,000 characters, as JDA does. Failed first:
- `LifecycleTests.aDigestOfAnySizeFitsOneDiscordMessage_DEV20`: with 15 and 16 items, "Content may not be longer than 2000 characters". The 1- and 8-item cases already passed.
- `digestAndInboxLinesCantCarryAFakeLink_DEV20`: the digest kept `](https://evil.example`.
- `oneFailingDigestDoesntStopTheOthers_DEV20`: the error escaped `runDue`.
- `DmComposerTests.aManyLineMessageStillFitsOneDiscordMessage_DEV20` and `aCombinedDmTakesOnlyTheItemsThatFit_DEV20`.
- `CombinedDmTests.manyLineAlertsStillGoOutAndNothingQueuedIsLost_DEV20`.

All pass now, and every existing test passes under the new length check. Clean build: **509 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not run live (F-18, F-19).

## DEV-21 verification — 2026-12-23
New `MessageLifecycleTests`, end to end through ingest, pipeline and dispatcher:
- `aMessageJournaledWithoutTextIsNeverDecidedLater_DEV21` **failed first**: 4 decisions about a text-less `@everyone` message after the sweeper ran. It now passes.
- `anAlertEditedToSomethingCalmBeforeSendingIsNotSent_DEV21`, `anOlderEditArrivingLateChangesNothing_DEV21`, `theSameEventTwiceGivesOneOutcome_DEV21` and `deletesRemoveFromTheInboxAndCancelQueuedDms_DEV21` passed at once. The existing code already handled them; they now guard against regressions.

Clean build: **514 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not run live (L-13, L-14).

## DEV-22 verification — 2026-12-23
New `MemberControlTests` (4, end to end):
- `switchingToDigestOnlyMovesAQueuedDmToTheDigest_DEV22` **failed first**: the queued DM was sent. It now passes: no DM, decision `DIGEST` with `DELIVERY_MODE_DEFERRED`, the item in the pending digest, outbox `MOVED_TO_DIGEST`.
- `currentModeStillLetsImportantAndCriticalDmsThrough_DEV22`: always-notify in Important-only mode, and a critical outage in Digest-only mode, still DMed.
- `pauseAndForgetInOneServerLeaveTheOtherAlone_DEV22`: two servers.
- `aMemberWhoLeftGetsNothingUntilTheyOptInAgain_DEV22`.

The last three passed at once; the code already handled them. Clean build: **518 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not run live (U-94, U-95; P70 on a real account is U-75/U-76).

## DEV-23 verification — 2026-12-23
New `ExplanationTests` (26: 4 cases plus 22 one-per-reason checks) **failed first** against a stub: the cancelled, refused and on-its-way wording and the "would have been a DM" line were missing, and `RULE_NEVER` had no words. `LifecycleTests.whySaysADmWasNotSentWhenItWasCancelled_DEV23` (end to end: the member paused before sending) was proven by mutation: without the delivery status it fails. Clean build: **545 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED. Not run live (F-20, F-21).

## DEV-24 verification — 2026-12-23
`WebDashboardTests.aStalePageCantOverwriteNewerSettings_DEV24` **failed first**: the stale topics save returned 200 and overwrote the Discord change. It now covers topics and keywords refused with 409 and nothing changed, a fresh save and a save without `previous` both working, and notification settings refused when the mode changed meanwhile. Web build (`npm run build`, includes the TypeScript check) OK. Clean build: **546 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED. Not measured: keyboard-only use and screen-reader labels (live W-28), and the web flow in a real browser.

## DEV-25 verification — 2026-12-23
- **`CrossServerInboxTests` (5, end to end with the fixture server plus up to three more):**
  - the combined list, its order and its filters;
  - leaving, bot removed and no longer a member: the server is unavailable and its items are gone;
  - a server never joined doesn't appear;
  - combined digest on: one DM with both headings, both servers marked digested, once per day; proven by mutation, as with combining switched off the test fails;
  - off: one digest per server;
  - the preference is deleted when the last server is forgotten.
- **`WebDashboardTests.theAllServersInboxAndDigestChoiceAreTheMembersOwn_DEV25`:**
  - signed-in only (401);
  - `/inbox` forwarded to the app;
  - response shape;
  - an unknown outcome refused (400);
  - the preference saved only with the security header (403 without).
- **Builds:** web build OK; clean build **552 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED.

Not measured: the page in a real browser and with real Discord membership (W-29, W-30), and its speed with many servers. It reads up to 500 decisions per server per page.

## DEV-26 verification — 2026-12-23
- **`FollowUpTests` (7, end to end):**
  - a request that @mentions the member, with a deadline;
  - an unassigned action item stays unassigned;
  - Done, Dismiss and Reopen are per member, and only for their own follow-ups;
  - deleted messages and lost access drop out;
  - a cancellation is shown as written;
  - the incident timeline reads reported → fixed, and someone not alerted gets none;
  - forget clears the marks.
- **First run:** the five @mention tests found no follow-up. The fixture members skip native pings, so their @mention decisions are `SUPPRESS / NATIVE_PING_DUPLICATE`, which the inbox query leaves out. Follow-ups now read those too (never "never" rules), and all 7 pass.
- **`WebDashboardTests.followUpsAreTheMembersOwn_DEV26`:** 401 when signed out, `/follow-ups` forwarded, 403 without the header, 400 for an invalid state or a message that isn't the member's.
- **Builds:** web build OK; clean build **560 tests, 0 failures, 1 skipped**; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED. Not run in a real browser or on Discord (W-31, W-32).

## DEV-27 verification — 2026-12-23
New tests:
- `MessageSourcesTests` (4, end to end, each source off then on): an embed-only alert gets no DM, then a Redis DM; an attachment name matches *redis*; forum tags match; a scheduled event reaches a member who follows meetings, with an event link, then a "moved from … to …" revision and a "cancelled" one.
- `MessageMapperTests.extrasCarryRichEmbedsFileNamesAndForumTags_DEV27`: a rich embed is read, a link preview is not.
- `ScheduledEventListenerTests` (5): create, move, cancel and delete are read; start and end are ignored; external events are skipped.
- `GuildServiceTests.newSourcesAreOffUntilAnAdminTurnsThemOn_DEV27`: off by default, versioned, audited, `readsSource`.
- `AdminCommandsTests.extraSourcesAreShownAndOneButtonEachTogglesThem_DEV27`, plus the existing setup test now expecting the new row.
- The web admin policy test now saves sources.

Clean build: **572 tests, 0 failures, 1 skipped** (49 s); `check_contracts.py` → ALL CHECKS PASSED. One earlier full run stalled for 9 minutes after the tests had finished and was stopped; the repeat took 49 s (a Docker/Testcontainers hiccup, not a test). Not run on Discord: real embeds, forum tags and scheduled events (S-20, S-21).

## DEV-28 verification — 2026-12-23
`TimingControlsTests` (6, end to end):
- a snoozed rule doesn't match, other members still do, it matches again after resume, and only your own rule can be snoozed;
- a temporary keyword matches until it expires, then stops and isn't listed; the saved keywords are unchanged; 31 days is refused;
- a digest-only rule sends to the digest with `RULE_DIGEST_ONLY`, but a critical outage still DMs;
- a reminder arrives once at the chosen time;
- deleted and cancelled messages cancel their reminders, quiet hours postpone, Quiet mode keeps it in the inbox;
- reminders only for the future, within 30 days and for your own items; forget deletes them.

These were new methods, so the first red was a compile failure. Three behaviour mutations were caught: matching ignoring snoozes, no digest-only cap, and no "cancelled" check on reminders.

`WebDashboardTests.timingControlsOnTheWeb_DEV28` covers: CSRF required (403), invalid snooze and too-long temporary refused (400), snooze, resume and the temporary add/remove round trip, a reminder for someone else's message refused.

Clean build: **579 tests, 0 failures, 1 skipped**; web build OK; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED. Not run on Discord or in a real browser (F-22, F-23).

## DEV-29 verification — 2026-12-23
`SearchAndSavedTests` (4, end to end, two servers):
- search is case-insensitive and works across servers; a phrase search; the topic filter; a 1-character search is refused;
- deleted messages, expired text and lost access can't be found;
- saved items are references with no text column, stay past the 7-day window, and disappear when their message is deleted;
- only your own visible items can be saved, unsave works, and forget removes them.

A mutation that skips the visibility re-check for saved items is caught.

`WebDashboardTests.searchAndSavedItemsOnTheWeb_DEV29` covers 401, 400 for a 1-character search, saved mode, 403 without the header, and 400 for someone else's message.

Clean build: **584 tests, 0 failures, 1 skipped**; web build OK; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED. Not measured: search speed with many servers (it scans up to 500 recent items per server and decrypts their text), and the page in a real browser (W-33, W-34).

## DEV-30 verification — 2026-12-23 (meaning matching benchmark)
| Holdout (61 synthetic cases) | Rules (today) | Rules + local fuzzy | OpenAI embeddings | Rules + embeddings |
|---|---|---|---|---|
| F1 | 0.226 | 0.395 | **0.690** | 0.650 |
| Recall: same word, other form or typo (15) | 0.267 | 0.933 | 0.933 | 0.933 |
| Recall: other words (30) | 0.100 | 0.100 | **0.867** | 0.867 |
| Unrelated chat matched (of 16) | 1 | 4 | 1 | 2 |
| Corpus messages given a topic their labels lack (of 960) | 305 | 455 | 522 | 661 |

- **How the numbers were produced:** offline numbers from `SemanticBenchmarkTests` (pinned). Embeddings from one live run of `SemanticEmbeddingsLiveTests`: model `text-embedding-3-small`, threshold 0.27 from *tune*, 12,467 tokens, synthetic text only, key read from `bot/.env` and never printed.
- **Fixes and decisions along the way:**
  - The first run of the offline benchmark exposed a split bug in the set: every "variant" case was in *tune*. It was re-split so each kind is in both parts before any number was recorded.
  - The local matcher was **not** tuned against the holdout errors afterwards, to avoid fitting the test.
- **Limits:**
  - One author wrote the set, the labels and the local matcher, so treat these as indications.
  - The corpus labels are incomplete.
  - Jev wasn't measurable (key rejected).
- **Builds:** clean build **586 tests, 0 failures, 1 skipped**; `check_contracts.py` → ALL CHECKS PASSED.

## DEV-31 verification — 2026-12-23
`SetupTemplatesTests` (3):
- five templates, with only real topics, kinds and modes;
- the setup message offers them, and a template's topics are pre-selected;
- choosing one calls nothing on the enrollment service (no opt-in) and only fills the draft.

`WebDashboardTests.setupTemplatesAreOfferedAndOptInStaysExplicit_DEV31` checks the 5 templates are in the workspace and the member is still not opted in.

Clean build: **590 tests, 0 failures, 1 skipped**; web build OK; `check_contracts.py` → ALL CHECKS PASSED. Not tested automatically: keyboard-only use and screen readers (there's no browser test setup; live W-35, W-28), and real Discord (U-96).

## Mention-DM setting verification — 2026-12-23
- `MemberControlTests.aMemberCanAskForTheBotsDmOnTopOfDiscordsPing`: a mention is skipped by default (`NATIVE_PING_DUPLICATE`); after the switch it's `IMMEDIATE` and a DM is sent.
- `AttentionCommandsTests.notificationsSayWhatHappensWhenYouAreMentioned` checks both states of the text.
- `WebDashboardTests.theNativePingChoiceIsShownAndSaved` checks it's shown, saved and stored.

Clean build: **593 tests, 0 failures, 1 skipped**; web build OK; `check_contracts.py` → ALL CHECKS PASSED. Not run on Discord (U-102).

## Age-restricted opt-in verification — 2026-12-23
`AgeRestrictedTests` (3, end to end):
- with the server off, nothing is stored;
- with the server on, a member who isn't opted in is never considered, and once they opt in they get the DM;
- opting out cancels a queued DM (`AGE_RESTRICTED`) and hides the inbox item, which also stays hidden when the server turns it off.

Three mutations are caught: removing the ingest check, the candidate check, or the send-time check each makes a test fail. The admin, member and web tests are extended. An older client's admin save without the new field still works (caught and fixed during this change: it returned 400 at first).

Clean build: **596 tests, 0 failures, 1 skipped**; web build OK; `ModularityTests` pass; `check_contracts.py` → ALL CHECKS PASSED. Not run on Discord (P-67, S-29).
