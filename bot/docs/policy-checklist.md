# Discord policy checklist (M0)

Status: **open — must be completed before the bot runs on any server that isn't our private test guild.** This is an engineering checklist, not legal advice. Sources: [references policy gate](../../docs/library/references.md#blocking-policy-gate--external-bot) (DIS-09 Developer Policy, DIS-10/11 privileged intents, DIS-12 portal/terms).

## A. What the bot does with Discord data (our answers)

| Question | Our answer (V1 design) | Where enforced |
|---|---|---|
| Which data do we read? | Messages in channels the server admin includes; member roles of opted-in members only | V-ING-03..06, member cache policy |
| Why do we need message content? | Core function: deciding whether a message matters to a member who asked to be told | F4; limited mode F16 if not granted |
| Do we profile users or relationships? | No. Only settings the member chose explicitly. No inferred interests, no behavioural learning, no social graph | Policy gate, D2 in plan README |
| Do we train AI/ML on message content? | No. Tuning uses aggregate feedback counts and a synthetic corpus only | F8, §6.10 |
| Do we send content to a third party? | Not by default (rule-only). Optional AI only if the bot operator configures a key **and** a server admin confirms a notice naming the services: TypeSafe Jev (decisions: unclear messages, meaning match, close calls) and Claude (Anthropic) or ChatGPT (OpenAI) (writing: rule drafts, one-line summaries). Only redacted text (no ids, mentions, typed handles, emails, phone numbers, secrets or tokens; links cut to their host; ≤ 1,000 chars), never who wrote it or who follows what; never for excluded channels, private threads under *skip private*, caught-up messages or shared alerts. AI summaries are cached only as long as the server keeps text and dropped on delete (DEV-06) | V-CFG-05, V-AI-01/02, M7, P68/P69, DEV-06 |
| How long do we keep content? | Encrypted, deleted after 24 h by default (max 72 h); metadata by retention_days | V-PRIV-02, retention job |
| Can users delete their data? | Yes: `/attention forget`; everything is also purged when the bot is removed | F12, F13, V-PRIV-03 |
| Do we DM people who didn't ask? | No. DMs only to members who opted in | V-ENR-*, F3 |
| Do we use self-bots or user tokens? | Never. The bot reads only servers that installed it with the bot permission; live tests post through allow-listed webhooks or by hand, never through user accounts | IngestGate (V-ING-01), `live_feed.py` |
| How are our own secrets handled? | Bot token, client secret, `CONTENT_KEY` and AI keys live only in `bot/.env` (git-ignored) or the host's environment; never printed (settings objects mask them; logs carry ids and counts; a bad key fails startup without echoing it); endpoints that could dump configuration are not exposed. Git history scanned 2026-12-22: no real secret ever committed | DEV-07, `LogHygieneTests`, `SecurityPropertiesTests`, `DiscordPropertiesTests`, `ModelPropertiesTests` |

## B. Must be done before any real server

- [ ] **Reset the Discord bot token** (Developer Portal → Bot → Reset Token) and put the new one in `bot/.env`. The current token was pasted in a chat during testing (R10). **Checked 2026-12-22 by hash comparison (no value shown): the token in `bot/.env` is still the exposed one — not yet reset.** Blocks R-SEC-23 and any wider testing.
- [ ] Record who may take part in live tests (consenting test accounts only) and which servers; no monitoring of servers or people that didn't agree.

- [ ] Re-read the current Developer Policy and Developer Terms (dates change); record the revision date here.
- [ ] Request/enable the `MESSAGE_CONTENT` and `GUILD_MEMBERS` privileged intents in the Developer Portal with an accurate use-case description (section A). While fewer than 10,000 unique users can see the app this is a portal toggle; above that it needs review, renewed every year (DIS-11; Discord changed the rule from 100 servers on 10 June 2026: https://docs.discord.com/developers/gateway/getting-started-with-privileged-intent-review).
- [ ] Publish a privacy policy and terms of service URL in the app settings, matching section A.
- [ ] Confirm that "follow a person" rules (explicit, user-chosen) are acceptable and not "relationship profiling" (open question in [review-findings](../../docs/plan/review-findings.md)). Until answered, ship with person rules disabled by default.
- [ ] If the optional model is used — TypeSafe Jev, checked 2026-12-06 on docs.typesafe.ai: states "Jev is not trained on customer requests or responses"; **zero data retention only for enterprise customers**; retention, region and subprocessor terms are on their Legal page (not yet reviewed). Before enabling on any real server: read https://docs.typesafe.ai/legal.md, decide whether ZDR is required, name TypeSafe in the privacy policy, and ask Discord question 4 below.
- [ ] Verify the Discord limits the plan depends on against the pinned discord-api-docs revision (DIS-07): 3 s interaction ack, 15-min token, 100-character custom id, 25 select options, 5 action rows, 50 req/s global rate limit.
- [ ] Use a product name without "Discord" in it (brand guidelines).

## C. Questions to send to Discord developer support

1. Is notifying an opted-in member about messages in channels they can already see, based only on rules they configured, an acceptable use of message content?
2. Are explicit "notify me when this member posts" rules allowed, given the restriction on profiling relationships?
3. Is storing encrypted message content for up to 24–72 hours (for thread context and clustering) acceptable, or should we keep only derived signals?
4. If a server admin enables a third-party structured-output model, what disclosures does Discord expect?

Record answers (date, who, link) below.

| Date | Question | Answer | Link |
|---|---|---|---|
| | | | |
