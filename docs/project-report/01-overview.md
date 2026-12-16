# 1. Overview

## 1.1 The problem

Busy Discord servers (engineering teams, open-source projects, communities) produce more messages than anyone can read. Discord's own tools are blunt:
- **Notifications are per channel or per mention.** You either hear about everything in a channel, or only when someone tags you.
- **Important messages get buried.** An outage report, a deadline or a request addressed to you can scroll past in a busy channel.
- **Muting helps against noise but makes you miss the few things that matter.**

People end up choosing between noise and missing things.

## 1.2 The idea

An assistant that reads the channels a member can see and decides, **per member**, whether a message matters to them:
- **Right away** (a direct message, DM) when it is urgent and relevant: "the API you own is down".
- **Later** in a daily digest, when it is relevant but can wait.
- **In an inbox** they can check, when it is loosely relevant.
- **Not at all**, when it isn't relevant: chatter, other teams' topics.

Every decision is explainable ("Why am I seeing this?"), driven only by what the member explicitly chose, and limited to channels the member is allowed to see.

## 1.3 Two tracks

| | Track A: external bot (built) | Track B: native Discord feature (designed) |
|---|---|---|
| What | A Discord bot (an app servers install) that sends DMs | A feature inside Discord's own client and backend |
| Who can build it | Anyone, with Discord's public bot API | Only Discord |
| Status | **Built, tested, running live** | Design document only ([native blueprint](../plan/native-technical-blueprint.md)) |
| Strength | Works today on any server that installs it | Could use client state (what you've read, what's on screen) and native notifications |
| Limit | Sees only what the bot API exposes; members must opt in; delivers by DM | Needs Discord to build and ship it |

The rest of this report is about Track A unless it says otherwise.

## 1.4 Principles the bot follows

1. **Opt-in only.** Nothing is done for a member until they run `/attention setup` and agree to the notice.
2. **Permission first.** A member hears only about messages in channels they can open, as Discord's own permission system decides: category, channel, role and member settings. This is checked three times: before deciding, before sending, and when reading the inbox. The one exception is set explicitly by an admin and never shows message text (§2.9).
3. **Explicit, explainable choices.** Topics, keywords, kinds of message, channels and own rules are chosen by the member. Nothing is inferred behind their back. Every notification has a "Why?" button.
4. **Quiet by default.** Most messages are never pushed. On the test corpus about 4.5 % of messages were worth an interruption.
5. **Privacy by design.** Message text is encrypted and deleted after a short retention (24 h by default, at most 72 h), and immediately when the message is deleted. Logs contain ids and counts only.
6. **Works without AI.** Built-in rules decide. An optional AI model can help with unclear messages, only if the server admin turns it on, and only with redacted text.

## 1.5 Scope

**In scope (built):** installing and setting up the bot on a server; member opt-in and preferences; reading messages; understanding them (kind, topics, urgency); per-member decisions; DMs, digest and inbox; feedback; editing and deleting; own rules; server topics; admin-approved alert sharing; privacy and retention; operations (metrics, alerts, container); automated and live testing.

**Out of scope (by decision):**
- Regex rules and "person" rules (following a specific person), which wait for Discord policy answers.
- Multi-process scaling.
- A web dashboard.
- Mobile push outside Discord.
- The native client feature.

## 1.6 Timeline

| Date | Phase |
|---|---|
| 2026-11-26 | Research, chat archive, first architecture documents |
| 2026-12-06 | Full review, technical plan, then milestones M0–M9 built in one day; benchmarks, 1-hour soak |
| 2026-12-07 | First live run on a real Discord server; combined urgent DMs; all-channels mode |
| 2026-12-11 | Members' own criteria, server topics, admin-approved sharing, clickable DMs, 103-case live test plan, this report |

Details: [change log](07-change-log.md), [work log](09-work-log.md).
