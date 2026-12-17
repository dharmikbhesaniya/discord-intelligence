# Implementation audit — plan vs. bot (M0–M8)

Date: 2026-12-06. Compares every item of the [bot technical blueprint](bot-technical-blueprint.md) and the [plan README](README.md) with the code in [bot/](../../bot/). "Evidence" names the automated test (in `bot/src/test/java/app/attention/…`) that fails if the item is removed or broken. Full suite: **268 tests, 0 failures** (1 skipped: real-Jev comparison, needs an API key).

Status legend: ✅ done and tested · ✅* done, verified manually or by a run (not a unit test) · ⏸ deliberately deferred (reason given) · ❌ not done.

## 1. Milestones

| Milestone | Status | Notes |
|---|---|---|
| M0 Contracts & data | ✅ | policy v2, schemas, lexicons, fixture guild, 39 golden decision cases, 40 golden + 106 development understanding cases, 1,000-row corpus, checker |
| M1 Skeleton | ✅ | Java 21, Spring Boot 4.2, JDA 6.7, fail-fast startup |
| M2 Config & enrollment | ✅ | `/admin setup`, `/attention …`, audit |
| M3 Ingestion | ✅ | encrypted journal, edits/deletes, purge, catch-up |
| M4 Candidates & auth | ✅ | rule index, fail-closed access incl. private threads |
| M5 Decide & deliver | ✅ | decision table (contract), lanes, outbox, dispatcher |
| M6 Lifecycle | ✅ | digest, inbox, why, feedback, edits/deletes, purge |
| M7 Model adapter | ✅ | Jev client behind rules; real-Jev comparison needs a key ⏸ |
| M8 Hardening | ✅ | load/burst/fan-out, 1 h soak, chaos, metrics + alerts, security review, SBOM + vulnerability scan, container image |
| M9 Submission | see [bot/docs/submission.md](../../bot/docs/submission.md) | demo video needs a live Discord server |
| Web dashboard (after the plan) | ✅ | Discord sign-in, member and server-owner workspaces, REST API (`WebDashboardTests`, `DevLoginGuardTests`); reviewed in P65; management endpoints on private port 8081 |

## 2. Application flows (blueprint §5)

| Flow | Status | Evidence |
|---|---|---|
| F1 Install | ✅ | `GuildServiceTests.installCreatesSafeDefaultsAndIsIdempotent` |
| F2 Admin setup | ✅ | `GuildServiceTests`, `AdminCommandsTests`; *Read all channels* with skip list and private-channel switch (P60): `ChannelScopeTests`, `AdminCommandsTests.allChannelsModeOffersPrivateToggleAndASkipList`; verified live on Discord |
| F3 Member opt-in | ✅ | `EnrollmentServiceTests.optInRecordsConsentAndInitialProfile_V_ENR_03` |
| F4 Message → notification | ✅ | `PersonaDemoTests.outageReachesEveryoneWhoMustKnowFastAndNobodyElse_M5_exit` |
| F5 Edit | ✅ | `LifecycleTests.editBeforeSendingReplacesTheDm_F5`, `editAfterSendingWithoutEscalationOnlyUpdatesTheInbox`, `editThatEscalatesSendsOneUpdate` |
| F6 Delete | ✅ | `LifecycleTests.deleteCancelsPendingDmsImmediately_F6`, `IngestServiceTests.deleteWipesTextOfEveryRevisionAndBlocksLaterEdits_F6` |
| F7 Permission change | ✅ | re-checked at send (`PersonaDemoTests.accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07`) and read (`LifecycleTests.inboxShowsRecentItemsAndRechecksAccess_V_AUTH_08`); no separate listener by design (P40) |
| F8 Feedback | ✅ | `LifecycleTests.feedbackOnlySuggestsAndChangesNothingUntilApplied_V_FB_03` and 3 more |
| F9 Digest | ✅ | `LifecycleTests.digestArrivesOnceAtTheChosenLocalTime_F9`, `digestSkipsDeletedAndNoLongerVisibleItems` |
| F10 Inbox | ✅ | `LifecycleTests.inboxShowsRecentItemsAndRechecksAccess_V_AUTH_08` |
| F11 Quiet hours / pause | ✅ | golden D002, D010, D032; `SmallPartsTests.quietHoursHandleOvernightRangesAndTimeZones`; `EnrollmentServiceTests.pausedMembersAreNotCountedAndCanResume` |
| F12 Forget | ✅ | `LifecycleTests.forgetAlsoDeletesDecisionsDeliveriesAndFeedback_V_PRIV_03` |
| F13 Bot removed | ✅ | `LifecycleTests.removedServerIsPurgedCompletelyAfterRetention_acceptance7` |
| F14 Model outage | ✅ | `ModelIntegrationTests.modelOutageLosesNothingAndStaysFast_acceptance5`, `failuresFallBackToRulesAndOpenTheBreaker_F14` |
| F15 Gateway downtime | ✅ | `BackfillPlannerTests`, `ChaosTests.databasePauseDelaysButLosesNothing` (edits/deletes during downtime not recoverable, P26) |
| F16 Limited mode | ✅ | `TrackThisTests.limitedModeMessageWithoutTextIsNotifiedOnceSomeoneTracksIt_gate9` (added M8) |

## 3. Validation catalogue (blueprint §9) — 76 checks

| Group | Done | Notes |
|---|---|---|
| V-ING-01…11 | 11/11 ✅ | `IngestGateTests`, `IngestServiceTests`, `ContentNormalizerTests`; V-ING-04 in both channel modes (`ChannelScopeTests`); V-ING-11 via the decision table age rule (golden D015) |
| V-CFG-01…06 | 6/6 ✅ | `AdminCommandsTests`, `GuildServiceTests` |
| V-ENR-01…03 | 3/3 ✅ | `EnrollmentServiceTests` |
| V-RULE-01, 04, 05, 07 | 4/4 ✅ | `KeywordsTests`, `ProfileServiceTests`, `CandidatesIntegrationTests.profileChangesApplyToTheVeryNextMessage_V_RULE_07` |
| V-RULE-06 | ✅ | Member rules (P62): `CustomRulesTests`, `RuleProposerTests`; server topics (P63): `ServerTopicsTests` |
| V-RULE-02, 03 | ⏸ | No regex rules, no person rules in V1. Person rules wait for Discord's policy answer (policy checklist C2) |
| V-AI-01…07 | 7/7 ✅ | `ModelIntegrationTests`, `JevModelTests`, `ModelSafetyTests` |
| V-AUTH-01…08 | 8/8 ✅ | `CandidateEngineTests`, `JdaMemberAccessTests`, `PersonaDemoTests`, `LifecycleTests`; admin-approved sharing exception (P64): `AlertSharingTests` |
| V-DEC-01…10 | 10/10 ✅ | golden decision cases (39), `PersonaDemoTests`; V-DEC-10 added in M8 (`ResolutionAndPrivacyTests.outageResolvedBeforeTheDmLeavesIsNotSent_V_DEC_10`) |
| V-DLV-01…08 | 8/8 ✅ | `PersonaDemoTests`, `DmComposerTests`, `LifecycleTests.buttonSignaturesAreBoundToTheMemberAndDecision_V_DLV_08` |
| V-FB-01…04 | 4/4 ✅ | `LifecycleTests` |
| V-INT-01…05 | 5/5 ✅* | Replies are immediate or deferred; setup drafts expire (`SetupDraftsTests`); all ephemeral; input limits (`KeywordsTests`, `ScheduleTests`). V-INT-02 holds by design (no long-lived interaction tokens). Ack time under real Discord load not measured (needs a live server) |
| V-PRIV-01…04 | 4/4 ✅ | `LogHygieneTests`, `IngestServiceTests.expiredTextIsPurged_V_PRIV_02`, `LifecycleTests`; V-PRIV-04 added in M8 (`ResolutionAndPrivacyTests.mentionsOfMembersWhoNeverOptedInAreNotStored_V_PRIV_04`) |
| V-OPS-01…03 | 3/3 ✅ | `DiscordPropertiesTests`, `FatalCloseWatcherTests`, startup runs |

**74 of 76 implemented and tested; 2 deliberately deferred** (regex and person rules).

## 4. Acceptance gates (blueprint §14)

| Gate | Status | Evidence / measured |
|---|---|---|
| 1 Different outcomes per persona; non-opted-in gets nothing | ✅ | `PersonaDemoTests`, `CandidateEngineTests.twoMembersGetDifferentCandidateSetsForDifferentMessages_M4_exit` |
| 2 No access → no decision, DM, digest or inbox item | ✅ | corpus hard rules (`CorpusPipelineTests`), `CandidateEngineTests`, `LifecycleTests` |
| 3 Revoked/deleted while pending → cancelled | ✅ | `PersonaDemoTests.accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07`, `deletedMessageIsNotSent_V_DLV_02` |
| 4 No duplicate DMs on duplicates/restarts | ✅ | `PersonaDemoTests.processingTwiceNeverDuplicatesDecisionsOrDms_V_DEC_01_V_DLV_01` (crash mid-send can repeat one DM: accepted, P35) |
| 5 Model outage → rules, nothing lost | ✅ | `ModelIntegrationTests.modelOutageLosesNothingAndStaysFast_acceptance5` |
| 6 Rate limits respected; closed DMs handled | ✅ | `PersonaDemoTests`, `ChaosTests.rateLimitStormBacksOffInsteadOfSpinning` |
| 7 Forget / removal → zero rows | ✅ | `LifecycleTests.removedServerIsPurgedCompletelyAfterRetention_acceptance7` (11 tables) |
| 8 Beats a keyword baseline | ✅ (M8) | push precision **0.902 vs 0.515**, urgent recall **0.936 vs 0.795** (`CorpusPipelineTests`) |
| 9 Limited mode works | ✅ (M8) | `TrackThisTests` |
| 10 Interactions < 3 s at load | ✅* | handlers do ≤ a few indexed queries (ms) and reply directly; not measured against real Discord |

## 5. Requirements (blueprint §14.1)

R1–R11: all ✅ through the evidence above. R11 (Discord limits and policy) is ✅ for code; the policy questions to Discord remain open (see §7).

## 6. Quality targets

| Target (plan) | Measured | Where |
|---|---|---|
| p95 decision ≤ 100 ms | **5 ms** (p99 58 ms; 4 ms over the 1 h soak) | [benchmark report](../../bot/docs/benchmark-report.md) |
| First DM ≤ 2 s | **max 328 ms** | benchmark report |
| 100 ev/s sustained, 3× burst bounded | 100/s and 300/s, backlog ≤ 4, 0 lost | benchmark report |
| 1 h soak, memory stable | 363,000 messages; heap flat (avg 64 → 65 MiB), 0 lost | benchmark report |
| Pushes ≤ 15 % of messages per persona | ≤ 0.6 % pushed, 4.5 % push-worthy | `CorpusPipelineTests` |
| Need-to-know reached | **94.5 %** | `CorpusPipelineTests` |
| Understanding (held-out golden, 40) | type 38, topics 38, urgency **33** (was 31), actionability 33 | `GoldenUnderstandingTests` |
| Understanding (development, 106) | 100 % / 100 % / **82 %** / 95 % | `DevSetTests` |
| Understanding (challenge, 60 tricky phrasings) | tune 26/26; holdout 15/20 when first measured (was 7/20), fresh holdout2 **11/14** | `ChallengeSetTests` |
| Conversation context (replies/threads, cross-posts, crowd confirmation) | ✅ | `ConversationContextTests` (P66) |
| Members' own message kinds | ✅ | `CustomKindsTests`, `WebDashboardTests`, `AttentionCommandsTests` (P67) |
| Optional AI help: Jev decides (second opinion, meaning match, close calls); Claude or ChatGPT writes (rule drafts, summaries); daily ceilings | ✅ (scripted Jev and writer, local fake Jev/OpenAI servers; real-key accuracy and cost not measured yet) | `AiHelpTests`, `CloseCallTableTests`, `JevModelTests`, `OpenAiGatewayTests`, `ModelGateTests`, `ModelPropertiesTests`, `WriterAnswerTests`, `ModelIntegrationTests` (P68, P69) |

## 7. Not verifiable here (needs you / a live server)

1. Running in a real Discord server with your bot token (the code paths are covered by tests with Discord replaced at the edges).
2. [Live permission checklist](../../bot/docs/live-permission-checklist.md) (Discord's own role/overwrite calculation).
3. Real TypeSafe Jev comparison (`JevComparisonTests`, needs `TYPESAFE_API_KEY`).
4. Discord policy answers and TypeSafe legal terms ([policy checklist](../../bot/docs/policy-checklist.md)).
5. User research (experiment E09) and the demo video.
