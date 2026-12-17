# Jev decisions + Claude/ChatGPT writer — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Jev makes every AI judgment (second opinion, meaning match, close calls); Claude or ChatGPT only writes
(summaries, rule drafts); hard daily ceilings on every AI call.

**Architecture:** `DecisionModel` (Jev) gains a bundled "understand" call (classification + yes/no per interest) and a
"close calls" call; `ClaudeGateway` becomes provider-neutral `WriterGateway` with Anthropic and OpenAI implementations;
`ModelGate` adds per-quota daily limits; `DecisionTable` gains a nudge; `AttentionEngine` holds close-call members at
DIGEST, asks Jev after commit, then settles them in a second transaction.

**Tech Stack:** Java 21, Spring Boot 4.2, Spring Modulith, Jackson 3, JDK `HttpClient` (OpenAI), Anthropic Java SDK 3.16,
Testcontainers.

**Spec:** `docs/superpowers/specs/2026-12-17-jev-decisions-and-writer-models-design.md`

## Global Constraints

- No model call inside a database transaction.
- No new Maven dependencies; golden decision cases and `policy-v1.json` unchanged; `decide(in)` behaves exactly as before.
- Only redacted text, interest labels and hints leave the bot; never member names or ids.
- Defaults: `jev-1.16.0`, `claude-haiku-5-5`, `gpt-6-luna`, `reasoning_effort` `none`; daily limits 3000 / 1000 / 300;
  band 0.05; meaning yes ≥ 0.8, top 5, ≤ 40 interests; close call UP ≥ 0.8, DOWN ≤ 0.2, ≤ 5 labels.
- Tests never reach the network (`@IntegrationTest` blanks every key).
- Commit only when the owner asks (project rule) — "Commit" steps below are skipped.

## Review Focus

1. Jev answers only some questions (missing or out-of-range `interest_3`) → the valid answers still count.
2. Jev fails during a close call → close-above member still gets the DM, close-below stays in the digest.
3. Daily limit reached → rules alone for that job only; counter resets on the next UTC day.
4. OpenAI rejects a parameter (HTTP 400) or cuts the answer (`length`) → no summary, nothing else changes.
5. Labels are members' own words → redacted (no mentions, emails, secrets) in the Jev request.

---

### Task 1: Roles, limits and keys in configuration

**Files:** Modify `understanding/ModelProperties.java`, `understanding/ModelConfiguration.java`,
`src/main/resources/application.yml`, `compose.yaml`, `.env.example`, `bot/.env` (never print it).
Test: create `src/test/java/app/attention/understanding/ModelPropertiesTests.java`.

**Interfaces — Produces:**
- `ModelProperties(String decision="auto", String writer="auto", Duration timeout=3s, double minRuleConfidence=0.7,
  int callsPerMinutePerGuild=60, double closeCallBand=0.05, DailyLimits dailyLimits, Jev jev, Claude claude,
  OpenAi openai, Features features)`
- `DailyLimits(int jev=3000, int closeCalls=1000, int writer=300)`; `Jev(baseUrl, model="jev-1.16.0", apiKey)`;
  `OpenAi(model="gpt-6-luna", apiKey, baseUrl="https://api.openai.com", reasoningEffort="none")`;
  `Features(meaningMatch, closeCalls, ruleDrafts, summaries)` all true.
- `boolean decisionsEnabled()` (Jev key and decision ≠ none), `String effectiveWriter()` ("claude"|"openai"|"none"),
  `boolean writerAvailable()`, `@AssertTrue isConfigurationValid()` (decision ∈ auto|jev|none, jev needs key;
  writer ∈ auto|claude|openai|none, explicit ones need their key).
- Conditions `JevConfigured`, `WriterIsClaude`, `WriterIsOpenAi` mirroring the above from `Environment`.

- [ ] Test `ModelPropertiesTests`: `auto` with only Claude key → `decisionsEnabled()==false`, `effectiveWriter()=="claude"`;
  with Jev + OpenAI keys → `true`, `"openai"`; Claude + OpenAI → `"claude"`; `writer=openai` without key → invalid;
  `decision=none` with Jev key → `false`; `toString()` never contains a key.
- [ ] Implement; yml keys `attention.model.{decision,writer,close-call-band,daily-limits.*,openai.*,features.close-calls}`
  bound to `ATTENTION_DECISION_MODEL`, `ATTENTION_WRITER_MODEL`, `ATTENTION_AI_CLOSE_CALL_BAND`,
  `ATTENTION_JEV_DAILY_LIMIT`, `ATTENTION_CLOSE_CALL_DAILY_LIMIT`, `ATTENTION_WRITER_DAILY_LIMIT`, `OPENAI_API_KEY`,
  `ATTENTION_OPENAI_MODEL`, `ATTENTION_OPENAI_REASONING_EFFORT`, `ATTENTION_JEV_MODEL`, `ATTENTION_AI_CLOSE_CALLS`;
  remove `ATTENTION_MODEL_PROVIDER` everywhere; `IntegrationTest` also blanks `attention.model.openai.api-key`.
- [ ] Run `./mvnw -q test -Dtest=ModelPropertiesTests` → PASS.

### Task 2: Daily limits and token counting

**Files:** Modify `understanding/ModelGate.java`; create `understanding/ModelUsage.java`.
Test: create `src/test/java/app/attention/understanding/ModelGateTests.java`.

**Interfaces — Produces:**
- `enum ModelGate.Quota { JEV, CLOSE_CALLS, WRITER }`
- `<T> Optional<T> call(long guildId, String feature, String provider, Quota quota, Supplier<T> call)`; over the day's
  limit → empty, counter `attention.model.calls{feature,result=DAILY_LIMIT}`, one WARN per quota per day.
- package-private `Supplier<LocalDate> today` (UTC) so tests can move the day.
- `ModelUsage.record(String provider, long inputTokens, long outputTokens)` → counter
  `attention.model.tokens{provider,direction}`.

- [ ] Test `dailyLimitStopsOnlyThatQuotaUntilTheNextUtcDay`: writer limit 2 → third WRITER call empty and supplier not
  invoked; a JEV call still runs; after `today` moves one day, WRITER runs again.
- [ ] Test `tokensAreCountedPerProviderAndDirection`.
- [ ] Implement; run `-Dtest=ModelGateTests` → PASS.

### Task 3: Writer = Claude or ChatGPT

**Files:** Rename `ClaudeGateway.java` → `WriterGateway.java` (adds `String provider()`); modify `AnthropicGateway.java`
(provider "claude", records usage), `AiAssist.java` (writer only: drop MEANING feature, `matchInterests`, meaning
prompt/schema/parser; `Feature { RULE_DRAFTS, SUMMARIES }`; gate with `Quota.WRITER` and `g.provider()`); delete
`ClaudeModel.java`; create `OpenAiGateway.java`. Tests: create `OpenAiGatewayTests.java` (local
`com.sun.net.httpserver.HttpServer`, like `FakeJevServer`); rename `ScriptedClaude` → `ScriptedWriter`; adapt
`ClaudeAnswerTests` (drop meaning parsing tests).

**Interfaces — Produces:** `WriterGateway { String provider(); String model(); String ask(Ask, Duration); record Ask(...) }`
(Ask unchanged); `OpenAiGateway(ModelProperties.OpenAi, ModelUsage)`.

- [ ] Tests `OpenAiGatewayTests`: request has `model`, `messages[0].role=="developer"`, `messages[1].role=="user"`,
  `max_completion_tokens`, `reasoning_effort=="none"`, `response_format.type=="json_schema"`,
  `json_schema.strict==true`, `json_schema.name==purpose`, no `temperature`, `Authorization: Bearer <key>`;
  `stop` → content returned and usage recorded; `length` → unavailable "answer cut off"; `content_filter` or non-null
  `refusal` → "refused"; HTTP 400/429/500 → unavailable; slow server → unavailable within timeout + 1 s.
- [ ] Implement `OpenAiGateway.ask` with JDK `HttpClient` (per-request `timeout(d)`), Jackson 3 `JsonMapper`.
- [ ] Run `-Dtest=OpenAiGatewayTests,ClaudeAnswerTests` → PASS.

### Task 4: Jev Call A — second opinion + meaning in one call

**Files:** Modify `understanding/DecisionModel.java`, `JevModel.java`, `Understanding.java`,
`attention/AttentionEngine.java` (Call A wiring; remove `meaningMatches`). Tests: modify `FakeJevServer.java`,
`ScriptedModel.java`, `JevModelTests.java`; integration in renamed `AiHelpTests.java` (from `ClaudeAssistTests`).

**Interfaces — Produces:**
- `DecisionModel.understand(UnderstandRequest, Duration) → Understood`;
  `record UnderstandRequest(String text, List<String> allowedEventTypes /* empty = don't classify */, List<InterestQuestion> interests)`;
  `record InterestQuestion(String label, List<String> hints)`;
  `record Understood(Optional<ModelSignals> signals, List<Double> interestYes /* per question, NaN = no valid answer */)`.
- `DecisionModel.closeCalls(String text, List<String> labels, Duration) → List<Double>` (NaN = no valid answer).
- `default ModelSignals evaluate(ModelRequest, Duration)` kept (classification only) for `JevComparisonTests`.
- `public record Understanding.Interest(String key, String label, List<String> hints)`;
  `public record Understanding.Understood(EventSignals signals, Set<String> meaning)`;
  `Understood understand(long guildId, String text, boolean mentionsSomeone, List<Interest> interests, boolean backfill)`;
  `EventSignals understand(long, String, boolean)` kept as shorthand; `boolean decisionsAvailable(long guildId)`.
- Jev question keys: `event_type`, `urgency`, `actionability`, `interest_<n>` (1-based), `now_<n>`.

- [ ] `JevModelTests`: rules sure + interests → request has only `interest_*` noul questions; rules unsure, no interests
  → only the three classification questions; partial answers (`interest_2` missing, `interest_3` = 1.7) → those NaN,
  others kept; noul answer shape `{"type":"noul","noul":0.93}`; close-call request has `now_1..n`.
- [ ] `AiHelpTests` (scripted Jev): meaning match reaches the designer with `MEANING:Customer complaints` and not
  IMMEDIATE; yes 0.79 ignored; no-access member never; one Jev call per message even when both parts are needed; no
  call for backfill or short text; labels in the request are redacted; consent required.
- [ ] Implement; run `-Dtest=JevModelTests,AiHelpTests,ModelIntegrationTests` → PASS.

### Task 5: Decision table nudge

**Files:** Modify `attention/DecisionTable.java`. Test: create `src/test/java/app/attention/attention/CloseCallTableTests.java`.

**Interfaces — Produces:** `enum DecisionTable.Nudge { NONE, UP, DOWN }`;
`DecisionResult decide(DecisionInput in, Nudge nudge, double band)`; `boolean closeCall(DecisionInput in, double band)`;
`decide(in)` = `decide(in, NONE, 0)`. Reasons `AI_CLOSE_CALL_UP` / `AI_CLOSE_CALL_DOWN`.

- [ ] Tests: keyword member (R .8, X .8) at urgency .8 → score .800 DIGEST; UP → IMMEDIATE with `AI_CLOSE_CALL_UP`;
  same in quiet hours → UP still DIGEST (`QUIET_HOURS_DEFERRED`) and `closeCall` false; urgency 1.0 non-critical type →
  .890 IMMEDIATE; DOWN → DIGEST; critical (INCIDENT, u 1.0), mentioned, or always-rule → DOWN ignored; relevance-floor
  DIGEST → UP ignored; score .79 → not a close call; golden contract tests unchanged.
- [ ] Implement (nudge after Part 1b, before Part 2); run `-Dtest=CloseCallTableTests,*Golden*,*Decision*` → PASS.

### Task 6: Call B in the pipeline

**Files:** Modify `attention/AttentionEngine.java`, `inbox/Explanations.java`, `delivery/DmComposer.java`.
Test: `AiHelpTests` (close-call section).

**Interfaces — Consumes:** Task 4 `Understanding.closeCalls(long guildId, String text, List<String> labels) →
Map<String, Double>` and `closeCallsAvailable(long guildId)`; Task 5 table API.

- [ ] Tests: close-below member + Jev yes 0.9 → IMMEDIATE, DM sent, reasons contain `AI_CLOSE_CALL_UP`; close-above +
  Jev 0.1 → DIGEST with `AI_CLOSE_CALL_DOWN`, no DM; Jev failing → close-above still IMMEDIATE (DM), close-below DIGEST;
  another member's DM on the same message is queued before Jev is asked; critical/mentioned member never asked about
  DOWN; at most one close-call Jev request per message with ≤ 5 `now_*` questions; no close call when AI is off.
- [ ] Implement: tx1 writes close-call members as DIGEST + `AI_CLOSE_CALL_PENDING` (no enqueue, metrics deferred);
  after commit ask Jev; tx2 re-reads cooldown/cap, re-runs the table with the nudge, updates the row
  (outcome, score, reasons, components `AI_now`), enqueues when IMMEDIATE. Explanations: "Jev judged it needed your
  attention now" / "Jev judged it could wait for your digest"; MEANING → "(matched by Jev)".
- [ ] Run `-Dtest=AiHelpTests` → PASS.

### Task 7: Admin wording and availability checks

**Files:** Modify `guild/AdminCommands.java` (notice; `modelConfigured(decision, writer, jevKey, claudeKey, openAiKey)`),
`web/JdaDiscordDirectory.java`, `web/AdminDashboardService.java`, `web-ui/src/components/AdminWorkspace.tsx`, rebuild
static UI. Test: adapt `AdminCommandsTests`.

- [ ] Notice names Jev for decisions (what it receives: redacted message, followed topic/kind labels) and the writer
  (Claude or ChatGPT: redacted long messages, a member's own description); never names, ids or recipient lists.
- [ ] Run `./mvnw test` (full) and `python3 tools/check_contracts.py`; `npm run build` in `web-ui`.

### Task 8: Report, docs, deploy

- [ ] Work log W-25, chapters 02–08, review findings P69, audit, security review (OpenAI vendor, R7), live cases,
  README env table, spec small updates (reason codes carry p in components).
- [ ] Rebuild and restart the Docker bot; health UP.
