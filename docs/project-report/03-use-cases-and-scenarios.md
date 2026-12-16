# 3. Use cases and scenarios

Each scenario gives the **situation**, the **steps**, the **output** and the **evidence**: the automated test or live check that shows it works. The 103 individual manual test cases are in [live-test-scenarios.md](../../bot/docs/live-test-scenarios.md).

**Personas** used throughout (the same as the automated test server):

| Persona | Role | Cares about |
|---|---|---|
| Backend developer | engineer, on call | backend, api, redis, postgres; incidents, requests, tasks, releases, security; #backend and #incidents important |
| DevOps / SRE | engineer, on call | kubernetes, aws, deploy, monitoring; keyword *sev1*; incidents, security, releases |
| Product designer | design | design, ui, accessibility; mutes kubernetes; meetings, decisions, deadlines, requests |
| Community moderator | moderator | community, events, hackathon; announcements, events, security |
| Product manager | pm | release, roadmap, customer; digest-only mode |

---

## UC-1 Production outage reaches exactly the right people, fast
- **Situation:** someone posts in #incidents: *Production Redis is down, checkout API returning 500 errors for everyone*.
- **Steps:** the bot reads the message, understands it as a critical incident (topics redis, api), finds the members whose settings match and who can open #incidents, scores each, and sends DMs.
- **Output:**
  - The backend developer, DevOps and the PM (who follows incidents, and critical alerts break through digest-only) get a DM within about a second.
  - The designer (can't open #incidents) and the moderator (doesn't follow incidents) get nothing.
- **Evidence:** `DemoScriptTests.scene1_outage`, `PersonaDemoTests`; live: DM 1.2–2.7 s after posting.

## UC-2 Chatter never interrupts
- **Situation:** *lol this meme about kubernetes is too real* in #random.
- **Output:** no DM for anyone; at most a "not shown" decision.
- **Evidence:** `DemoScriptTests.scene2_chatterIsNeverPushed`.

## UC-3 An imminent deadline
- **Situation:** *Hackathon registration closes in 20 minutes! Sign up now* in #announcements.
- **Output:**
  - The moderator (hackathon topic, announcements important) gets a **DM**.
  - The PM gets it in the **digest**: a deadline isn't critical, and they're digest-only.
  - The designer gets it in the **inbox**.
- **Evidence:** `DemoScriptTests.scene3_imminentDeadline`.

## UC-4 No double ping
- **Situation:** *@designer please review the onboarding mockups by Friday*.
- **Output:** no bot DM for the designer, because Discord already pinged them.
- **Evidence:** `DemoScriptTests.scene4_noDoublePingForADirectMention`.

## UC-5 A calm decision goes to the digest
- **Situation:** *We decided to delay the v2.4 launch by one week* in the private #leads channel.
- **Output:** the PM gets it in the daily digest. Nobody without access to #leads gets anything.
- **Evidence:** `DemoScriptTests.scene5_calmDecisionGoesToTheDigest`.

## UC-6 Muted topic wins
- **Situation:** *Workshop on Kubernetes basics next week* in #design.
- **Output:** nothing for the designer, who muted kubernetes.
- **Evidence:** `DemoScriptTests.scene6_mutedTopicIsRespected`.

## UC-7 Permission is the gate: category, channel, role, member
- **Situation:** a private category is visible to role `team-a`. Member B follows incidents.
- **Steps and output:**

| Step | B's access | Result |
|---|---|---|
| A posts an outage in a channel of that category | B lacks `team-a` | **no alert**; operator sees B "blocked by permissions" |
| give B `team-a`, A posts again | yes | **DM** |
| a channel in the category denies `team-a` itself | no | **no alert** (channel beats category) |
| a member-level allow for B on the channel | yes | **DM** (member override beats role) |
| remove the role | no | **no alert**, immediately |

- **Evidence:** `CandidateEngineTests`, `JdaMemberAccessTests`, `AlertSharingTests.withoutSharingNoAccessMeansNoAlert` (checks the blocked counter); manual cases P-01…P-51.

## UC-8 Private threads
- **Situation:** a private thread inside a channel B can see.
- **Output:** B is alerted only if B is a member of the thread or has Manage Threads.
- **Evidence:** `JdaMemberAccessTests.privateThreadNeedsMembershipEvenWithViewPermission_V_AUTH_03`.

## UC-9 Access lost before the DM leaves
- **Situation:** B's role is removed right after the message is posted, before the DM is sent.
- **Output:** the DM is cancelled (`ACCESS_REVOKED`).
- **Evidence:** `PersonaDemoTests.accessRevokedBeforeSendingCancelsTheDm_V_AUTH_07`.

## UC-10 Edit and delete
- **Situation:**
  1. A message is deleted before its DM leaves.
  2. A message is edited before its DM leaves.
  3. A message is edited from "latency looks high" to "API is down".
- **Output:**
  1. The DM is cancelled.
  2. The DM shows the new text.
  3. One "**Updated:**" DM.
- **Evidence:** `LifecycleTests.deleteCancelsPendingDmsImmediately_F6`, `editBeforeSendingReplacesTheDm_F5`, `editThatEscalatesSendsOneUpdate`.

## UC-11 Incident storm (P59)
- **Situation:** several urgent messages for the same member within seconds.
- **Output:** one DM every 5 s at most; the waiting items arrive together as *Also urgent (3 more)*.
- **Evidence:** `CombinedDmTests`. Under load the worst wait fell from 67 s to 12.2 s.

## UC-12 Fixed already
- **Situation:** an outage is reported and then marked resolved before the DM to a member leaves (they were queued).
- **Output:** that DM is cancelled (`RESOLVED_BEFORE_SEND`). A new outage later alerts again.
- **Evidence:** `ResolutionAndPrivacyTests.outageResolvedBeforeTheDmLeavesIsNotSent_V_DEC_10`.

## UC-13 Quiet hours, hourly limit, delivery modes
- **Situation:** a member sets quiet hours 23:00–08:00, max 6 per hour, or *Digest only*.
- **Output:** non-critical pushes wait for the digest; critical incidents still arrive.
- **Evidence:** golden decision cases D002, D010, D032; `SmallPartsTests.quietHoursHandleOvernightRangesAndTimeZones`.

## UC-14 "Why am I seeing this?" and "Not useful"
- **Situation:** a member gets a DM they don't want.
- **Steps:** **Why?** → explanation. **Not useful** → *Not relevant to me* → suggestion *Mute the topic redis* → **Apply**.
- **Output:** the topic is muted only after Apply.
- **Evidence:** `LifecycleTests.feedbackOnlySuggestsAndChangesNothingUntilApplied_V_FB_03`.

## UC-15 Own rule: words in a channel (P62)
- **Situation:** the designer wants to know right away when "build failed" appears in #general.
- **Steps:** `/attention rules` → **Add a rule** → words `build failed`, channel #general, *Notify me right away* → submit.
- **Output:** *the build failed again on main* in #general sends a DM (*your rule “build failed”*). The same text in #announcements doesn't trigger the rule.
- **Evidence:** `CustomRulesTests.wordsAndChannelRuleNotifiesRightAwayWhenNothingElseWould`.

## UC-16 Own rule from an example (P62)
- **Situation:** a member sees an outage message and wants "more like this".
- **Steps:** right-click → **Apps → Alert me like this** → the form is pre-filled (Incidents & outages, topics redis/api, this channel, notify right away) → Save.
- **Evidence:** `RuleProposerTests.anExampleMessageProposesItsKindTopicsChannelAndUrgency`.

## UC-17 Own rule in plain words (P62)
- **Situation:** the member types *alert me right away when prod is down or "deploy failed" in #qa-alerts*.
- **Output:** draft *“deploy failed” · topic prod · Incidents & outages · in #qa-alerts → notify me right away*, with **Save**, **Edit…** and **Cancel**. Channels the member can't see are never resolved.
- **Evidence:** `RuleProposerTests.plainWordsBecomeKindsTopicsQuotedPhrasesAndChannels`, `hiddenChannelNamesAreNotResolved`.

## UC-18 "Never" rule
- **Situation:** the backend developer adds the rule *staging → never notify me*.
- **Output:** *Production Redis is down on staging…* no longer reaches them, even though it is critical.
- **Evidence:** `CustomRulesTests.neverRuleBeatsTopicsAndEventTypes`.

## UC-19 Server topics (P63)
- **Situation:** the server's own word "qa" isn't a built-in topic.
- **Steps:** an admin runs `/admin topics action:add or update name:qa words:staging, test env`; a member picks **qa**.
- **Output:** *the staging database migration is running long* matches *topic qa* for that member.
- **Evidence:** `ServerTopicsTests`.

## UC-20 Admin-approved sharing (P64)
- **Situation:** the PM can't open #devops but follows incidents.
- **Steps and output:**
  - Without sharing: nothing.
  - After `/admin share action:add channel:#devops role:@pm`: an outage there sends the PM a **summary DM with no text and no link**.
  - A calm message there sends nothing.
  - Removing the share before sending cancels the DM.
- **Evidence:** `AlertSharingTests` (5 tests).

## UC-21 All channels mode (P60)
- **Situation:** the admin doesn't want to pick channels one by one.
- **Steps:** `/admin setup` → **Read all channels**, optionally skip some, optionally **Also read private channels**.
- **Output:** a message in any channel the bot can see is considered; skipped channels never are; private channels only when allowed.
- **Evidence:** `ChannelScopeTests`; live: a message in a channel never selected (#achievements) reached the member in 1.2 s.

## UC-22 Click through to the message
- **Situation:** a member wants to jump from the DM to the original message.
- **Output:** the bold kind and the quoted text in the DM are links to the exact message, as is the **Open message** button. The channel name opens the channel.
- **Evidence:** `DmComposerTests.headlineAndQuotedTextLinkToTheExactMessage`.

## UC-23 Bot restarts or loses Discord briefly
- **Situation:** the bot is down for a few minutes.
- **Output:** on restart it catches up on messages from the last hour (up to 100 per channel); old ones go to the inbox or digest. A transient startup failure (e.g. DNS) is retried automatically by Docker.
- **Evidence:** `BackfillPlannerTests`, `ChaosTests`.

## UC-24 Limited mode
- **Situation:** the bot runs without the Message Content intent.
- **Output:** only messages a member shares with **Apps → Track this** (or that mention the bot) are evaluated.
- **Evidence:** `TrackThisTests`.

## UC-25 Leaving and forgetting
- **Situation:** a member runs `/attention forget`, or the bot is removed from the server.
- **Output:** zero rows remain about that member, or that server after retention, across every table.
- **Evidence:** `LifecycleTests.forgetAlsoDeletesDecisionsDeliveriesAndFeedback_V_PRIV_03`, `removedServerIsPurgedCompletelyAfterRetention_acceptance7` (13 tables).

## UC-26 Web dashboard: add bot, configure personal alerts, and manage server settings
- **Situation:** a server owner wants to invite the bot to their server and configure policy via browser, while members want a visual UI for topics, keywords, channels, rules, schedule, and inbox feedback.
- **Steps and output:**
  - User signs in via Discord OAuth2 (or local dev sign-in when enabled), sees active servers and manageable servers without the bot, and clicks **Add Bot** (`permissions=66560`).
  - Server owner opens **Server Settings** (`/servers/:guildId/admin`) to toggle intelligence, DMs, AI model (with notice confirmation), channel scope, retention, custom server topics, and role alert sharing. Non-managers receive `403 Forbidden`; stale policy saves return `409 Conflict`.
  - Member opens **My Alerts** (`/servers/:guildId/member`), sees only channels they can view in Discord, opts in with consent, configures topics/keywords/channels/rules/schedule, reviews their 7-day inbox, submits feedback, or deletes all their data.
- **Evidence:** `WebDashboardTests` (4 integration test suites against PostgreSQL via Testcontainers and `MockMvc`).
