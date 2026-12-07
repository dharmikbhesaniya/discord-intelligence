# Security review (M8)

Date: 2026-12-06. Scope: the bot in `bot/` at milestone M8 (Java 21, Spring Boot 4.2, JDA 6.7, PostgreSQL 17, optional TypeSafe Jev). Method: threat walk-through against the blueprint (§9 validation catalogue, §12 security & privacy), code review of every SQL statement and every place data leaves the process, plus automated tests that fail if a control is removed (mutation-checked during M3–M7). This is an engineering review, not a penetration test or a legal assessment.

## 1. Threats and controls

| # | Threat | Control | Evidence |
|---|---|---|---|
| T1 | A member learns about a message in a channel they can't see | Access checked three times: before ranking, at send time, at read time (inbox, digest, why); fail closed; private threads need membership (JDA's `hasAccess` alone doesn't check this) | `CandidateEngineTests`, `JdaMemberAccessTests`, `PersonaDemoTests.accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07`, `LifecycleTests.inboxShowsRecentItemsAndRechecksAccess_V_AUTH_08`, live checklist |
| T2 | Someone clicks another member's DM buttons / forges a button id | HMAC-signed custom ids bound to action + decision + member; clicker must own the decision | `LifecycleTests.buttonSignaturesAreBoundToTheMemberAndDecision_V_DLV_08` |
| T3 | Message text leaks at rest | AES-256-GCM with key id; text deleted at TTL (≤ 72 h) and immediately on delete; keyed HMAC instead of plain hash | `ContentCipherTests`, `IngestServiceTests.storesTextEncryptedWithExpiry`, `expiredTextIsPurged_V_PRIV_02` |
| T4 | Message text or secrets leak through logs | Logs carry ids and counts only; secrets masked in `toString`; DEBUG-level lifecycle test | `LogHygieneTests` (DEBUG logging, full create/edit/send/fail/delete flow), `DiscordPropertiesTests.toStringNeverPrintsTheToken`, startup run showed no `TYPESAFE_API_KEY` in logs |
| T5 | Data sent to a third party (AI model) | Off by default; operator config **and** per-server admin confirmation of a notice; redacted text only (no ids, mentions, emails, secrets; ≤ 1,000 chars); vendor states no training | `ModelIntegrationTests.neverCalledUnlessTheAdminTurnedItOn_V_AI_01`, `modelSeesRedactedTextOnly_V_AI_02`, `ModelSafetyTests` |
| T6 | Prompt injection in a message changes decisions or triggers actions | Text is passed as data; model output is a closed schema (enum + numbers) validated before use; the model never chooses recipients or access | `JevModelTests.rejectsAnswersOutsideTheSchema_V_AI_03`, golden case U036 |
| T7 | SQL injection | All values are bound parameters. Two statements build SQL text: a constant column list (`DecisionQueries`) and policy updates, now restricted to an allow-list of column names with bound values (`GuildService.bump`, hardened in M8) | code review; `GuildServiceTests` |
| T8 | Mentions / mass pings via the bot | DMs set allowed-mentions to none and neutralise `@` in previews; the bot has no Send Messages permission in servers | `DmComposerTests.previewIsShortQuotedAndCannotPingAnyone_V_DLV_05`, install permissions `66560` |
| T9 | Spam / abuse of DMs | Opt-in only; one DM per member per 5 s (queued urgent items are combined into that DM, P59); global 30/s; hourly cap; cooldown per incident; feedback rate limit | `PersonaDemoTests.onlyOneDmPerMemberWithinFiveSeconds_V_DLV_06`, `CombinedDmTests`, `LifecycleTests.feedbackIsRateLimited_V_FB_04` |
| T10 | Profiling / behavioural tracking (Discord policy) | Explicit settings only; feedback changes settings only via an applied suggestion; tuning uses aggregate counts | `LifecycleTests.feedbackOnlySuggestsAndChangesNothingUntilApplied_V_FB_03` |
| T11 | Data kept after a member or server leaves | `/attention forget` deletes enrollment, rules, decisions, deliveries, feedback; removed servers purged after retention | `LifecycleTests.forgetAlsoDeletesDecisionsDeliveriesAndFeedback_V_PRIV_03`, `removedServerIsPurgedCompletelyAfterRetention_acceptance7` |
| T12 | Misconfiguration runs half-secure | Fail fast on missing/invalid token, content key, model key; fatal gateway close codes stop the app | `DiscordPropertiesTests`, `ContentCipherTests.keyMustBe32Bytes`, startup runs in M1/M3/M7 |
| T13 | Admin-only settings changed by a non-admin, or two admins overwrite each other | Manage Server checked live on every click; optimistic locking on policy | `AdminCommandsTests`, `GuildServiceTests.staleVersionIsRejected_V_CFG_04` |
| T14 | Container escape / host exposure | Distroless image, non-root user, no shell; only port 8080 | `Dockerfile` |
| T16 | Data about people who never opted in | Only author ids are journaled; mentions are filtered to opted-in members; text is kept only if someone in the server opted in | `ResolutionAndPrivacyTests.mentionsOfMembersWhoNeverOptedInAreNotStored_V_PRIV_04`, `IngestServiceTests.withoutOptedInMembersOnlyIdsAreKept_V_ING_06` |
| T17 | Reading more than needed (privileged intent) | Limited mode runs without Message Content; members share messages deliberately with *Track this* | `TrackThisTests` |
| T15 | Operational endpoints reveal internals | Actuator exposes only `health`, `info`, `prometheus`; health details hidden by default (`show-details: never`) | `application.yml` |

## 2. Accepted risks and open items

| # | Item | Status |
|---|---|---|
| R1 | **At-least-once delivery:** a crash after Discord accepts a DM but before the row is marked sent re-sends that DM; same for digests | Accepted (P35, P42); covered by `ChaosTests.restartWhileSendingResendsInsteadOfLosing` |
| R2 | **Long database outage:** ingestion waits for the database on the gateway thread; Discord events queue in memory. Beyond the 30 s connection timeout a message is lost and only new messages are recovered by the restart catch-up | Accepted for the POC (`ChaosTests.databasePauseDelaysButLosesNothing` covers a 3 s outage). Follow-up: bounded in-memory retry buffer |
| R3 | **Candidate cap 200:** a critical alert relevant to more than 200 members pushes to 200 and puts the rest in their inbox | Product decision pending (finding P48) |
| R4 | In-memory limits (per-member DM gap, feedback rate, model budget/breaker, caches) assume **one bot process** | Accepted for V1; move to Redis if scaled out (blueprint §3.2) |
| R5 | Prometheus endpoint has no authentication | Don't expose port 8080 publicly; scrape on a private network or put it behind a reverse proxy |
| R6 | Discord policy questions (person rules, content use, third-party model) | Open — [policy-checklist.md](policy-checklist.md) section C |
| R7 | TypeSafe retention terms (ZDR enterprise-only) not reviewed | Open — policy checklist section B |
| R8 | Live permission behaviour (roles, overwrites, private threads) not yet run on a real server | Open — [live-permission-checklist.md](live-permission-checklist.md) |

## 3. Dependencies and licences

- **SBOM:** generated on every build by Spring Boot's CycloneDX integration: `target/classes/META-INF/sbom/application.cdx.json` (99 runtime components, CycloneDX 1.6), also packaged in the jar.
- **Vulnerability scan (2026-12-06):** OSV-Scanner (`ghcr.io/google/osv-scanner`) on the SBOM: **no known vulnerabilities** in 99 packages. This sends only public package names and versions to osv.dev. Re-run before every release: `docker run --rm -v "$PWD/target/classes/META-INF/sbom:/src:ro" ghcr.io/google/osv-scanner:latest scan source -L /src/application.cdx.json`.
- **Licences:** 88 Apache-2.0, 3 MIT, 4 BSD variants / CC0, and dual-licensed logback (EPL-2.0/LGPL-2.1), jakarta.annotation (EPL-2.0/GPL-2.0 with classpath exception) and ArchUnit (Apache-2.0/BSD-4). One LGPL-2.1-only library, **trove4j** (a JDA dependency): fine for running the bot as a service and for shipping it unmodified as a separate jar; review if the bot is ever redistributed as a single repackaged binary.
- **Container:** `gcr.io/distroless/java21-debian12:nonroot` — runs as uid 65532, no shell or package manager (verified: `id` is not present in the image). Image size 370 MB.
