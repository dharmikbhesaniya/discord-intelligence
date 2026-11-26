# Discord Intelligence — Research and Reference Library

**Initial research edition: 2026-11-26**  
**Status:** living research inventory; source discovery and initial relevance assessment, not completed reproduction or architecture approval.

This library supports the [shared intelligence design](../architecture/shared-intelligence.md), [external Java bot](../architecture/external-bot.md), [native Discord proposal](../architecture/native-discord.md), [100-algorithm catalogue](../architecture/algorithm-catalogue.md), and [master report index](../report/master-index.md).

Our objective is to surface information a person needs to know, not maximize time spent or engagement. Every technique is subordinate to authorization, privacy, user control, usefulness, operational reliability and measured cost.

## How to read and maintain this library

- **P0:** blocking foundation or first experiment; **P1:** evaluate after baseline; **P2:** later research, not an MVP commitment.
- **Bot:** external Discord API integration; **Native:** hypothetical first-party architecture; **Both:** reusable concept only, subject to each track's data-use rules.
- Source types are intentionally explicit: official policy/specifications, engineering articles, papers, source repositories, vendor documents and product documentation.
- Each source was identified through public web research or its documented parent repository. The Phoenix and SimClusters repository paths follow their public README; full recursive code review, exact version/license audit and experiments remain open. Public source availability is not a license to copy implementation, data or weights.
- For every deeper study, record source ID, exact URL, access date, commit/tag or paper version, license/data terms, relevant file or section, verified claim, assumptions, adaptation, rejected alternatives, benchmark and linked ADR. Pin revisions before basing implementation on them.
- Historical architecture reports are evidence of published practices at the time, not guarantees about current private systems. Vendor benchmark claims require independent reproduction. Do not infer the cause of a specific X notification from public code.
- No external code, models or datasets have been imported by this change.

## Blocking policy gate — external bot

Read DIS-09, DIS-10, DIS-11 and DIS-12 before implementation. The current Discord Developer Policy restricts use of API data to necessary approved functionality; it prohibits using API data to profile users or relationships, and requires express Discord permission before training AI/ML on API-derived message content. User consent alone does not override platform rules. Data obtained from the Discord API must not be repurposed for profiling or unapproved model training.

Start with explicit user-configured notification rules and permitted narrow inference only after review of applicable terms, data transfers, retention and privileged intents. Use synthetic or independently licensed data for training/evaluation; do not assume test-guild consent creates an exception. Disable inferred user/relationship profiling, individual behavioral learning and unapproved training in the bot; graph/behavior research is reserved for the hypothetical native track or a separately approved use case. Seek written Discord clarification before any uncertain processing. Re-check permissions at delivery and read time, fail closed, minimize previews, and propagate deletion and revocation. See SEC-01–06.

This policy note supersedes conflicting historical bot brainstorming in the archive. Native Discord would require its own internal privacy, safety and legal approval and is not exempt from privacy requirements.

## 01 — X recommendation systems and notification ranking

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| XAI-01 | P0 | Both | [xAI — X Algorithm](https://github.com/xai-org/x-algorithm) | Repository | Study Home Mixer, Thunder, Phoenix, Grox, candidate-pipeline and published scoring/configuration boundaries. Adapt retrieval and ranking to need-to-know utility; never assume the release contains every production service or rule. |
| XAI-02 | P0 | Both | [Phoenix — model implementation](https://github.com/xai-org/x-algorithm/tree/main/phoenix) | Repository | Inspect retrieval and ranking training, synthetic examples and serving interfaces. Reproduce a small baseline on synthetic events before considering a neural model. |
| XAI-03 | P0 | Both | [Twitter — The Algorithm](https://github.com/twitter/the-algorithm) | Repository | Map historical Product Mixer, candidate sources, visibility checks, user signals, SimClusters and TwHIN into the proposed algorithm catalogue. Keep old and new architectures distinct. |
| XAI-04 | P0 | Both | [Twitter Pushservice](https://github.com/twitter/the-algorithm/tree/main/pushservice) | Repository | Study notification-specific candidate generation, ranking, eligibility and delivery; design fatigue budgets, suppression and missed-event utility independently from feed ranking. |
| XAI-05 | P1 | Both | [Twitter — The Algorithm ML](https://github.com/twitter/the-algorithm-ml) | Repository | Inspect model objectives, feature schemas and training/evaluation organization; use only permitted datasets. |
| XAI-06 | P1 | Native | [SimClusters](https://github.com/twitter/the-algorithm/tree/main/src/scala/com/twitter/simclusters_v2) | Repository | Community embeddings for authorized topic/project discovery; validate incremental updates and privacy boundaries. Not a bot user-profiling feature. |
| XAI-07 | P1 | Native | [GraphJet](https://github.com/twitter/GraphJet) | Repository | Study bounded real-time graph traversal for candidate generation, graph freshness and hot-node behavior; native-only relationship modeling subject to review. |
| XAI-08 | P1 | Both | [X recommendation notifications — Help Center](https://help.x.com/en/managing-your-account/how-to-receive-x-recommendations) | Product documentation | Compare recommendation notification controls and user expectations. Does not disclose reasons for any individual's specific notification. |

## 02 — Discord architecture and developer constraints

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| DIS-01 | P0 | Native | [How Discord Stores Trillions of Messages](https://discord.com/blog/how-discord-stores-trillions-of-messages) | Engineering article | Historical Cassandra-to-ScyllaDB migration, hot partitions and Rust data services. Use to design reference-only ingestion and partition-aware reads; stored message count is not messages per second. |
| DIS-02 | P0 | Native | [How Discord Indexes Trillions of Messages](https://discord.com/blog/how-discord-indexes-trillions-of-messages) | Engineering article | Study asynchronous indexing, bulk processing and Pub/Sub-backed pipelines; a precedent for decoupled derived data, not proof of the proposed event bus. |
| DIS-03 | P0 | Native | [Maxjourney — large guild fanout](https://discord.com/blog/maxjourney-pushing-discords-limits-with-a-million-plus-online-users-in-a-single-server) | Engineering article | Study guild processes, relays, passive connections and session fanout. Do not multiply message traffic by all guild members in the intelligence pipeline. |
| DIS-04 | P1 | Native | [How Discord Scaled Elixir to 5,000,000 Concurrent Users](https://discord.com/blog/how-discord-scaled-elixir-to-5-000-000-concurrent-users) | Engineering article | Historical process and session architecture; separate original communication plane from intelligence delivery. |
| DIS-05 | P1 | Native | [Using Rust to Scale Elixir for 11 Million Concurrent Users](https://discord.com/blog/using-rust-to-scale-elixir-for-11-million-concurrent-users) | Engineering article | Study CPU-sensitive data structures and cross-language optimization; benchmark before adopting Rust. |
| DIS-06 | P0 | Native | [Tracing Discord's Elixir Systems](https://discord.com/blog/tracing-discords-elixir-systems-without-melting-everything) | Engineering article | Trace a message across guild/session process boundaries with sampling and bounded overhead; propose end-to-end intelligence tracing. |
| DIS-07 | P0 | Bot | [Discord API Docs repository](https://github.com/discord/discord-api-docs) | Official specification | Canonical source for permissions, threads, application commands, interactions, OAuth2, rate limits and gateway events. Pin the reviewed revision before coding. |
| DIS-08 | P0 | Bot | [Gateway documentation](https://github.com/discord/discord-api-docs/blob/main/developers/events/gateway.mdx) | Official specification | Implement heartbeats, resume, reconnect, sequence tracking, shard routing and intent constraints; use REST for outgoing messages. |
| DIS-09 | P0 | Bot | [Discord Developer Policy](https://support-dev.discord.com/hc/en-us/articles/8563934450327-Discord-Developer-Policy) | Official policy | Binding platform constraints: purpose limitation, no API-data user/relationship profiling, restrictions on scraping and model training. Review before implementing AI or storing content. |
| DIS-10 | P0 | Bot | [Privileged Intents](https://support-dev.discord.com/hc/en-us/articles/6207308062871-What-are-Privileged-Intents) | Official documentation | Determine if message content and member data are necessary and authorized; design limited-capability mode when unavailable. |
| DIS-11 | P0 | Bot | [Changes to Privileged Intent Access](https://support-dev.discord.com/hc/en-us/articles/40281523410967-Changes-to-Privileged-Intent-Access-for-Discord-Apps) | Official documentation | Review current review thresholds and recurring approval obligations before public rollout; rules can change. |
| DIS-12 | P0 | Bot | [Discord Developer Portal](https://discord.com/developers/home) | Official documentation | Application registration, supported installation, review, developer terms and deployment checklist; obtain written clarification where needed. |
| DIS-13 | P1 | Both | [Discord policy updates August 2025](https://discord.com/safety/important-policy-updates-august-2025) | Official policy explanation | Use as historical privacy context; always prefer current governing terms for decisions. |

## 03 — Retrieval, ranking, recommendation and graph research

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| REC-01 | P0 | Both | [Deep Neural Networks for YouTube Recommendations (2016)](https://research.google/pubs/deep-neural-networks-for-youtube-recommendations/) | Paper | Two-stage candidate generation and ranking; compare candidate recall and latency before adding expensive per-recipient inference. |
| REC-02 | P0 | Both | [Recommending What Video to Watch Next: A Multitask Ranking System](https://research.google/pubs/recommending-what-video-to-watch-next-a-multitask-ranking-system/) | Paper | Separate objectives for relevance, urgency, actionability and negative interruption cost; avoid optimizing clicks alone. |
| REC-03 | P1 | Native | [Learned Task Relationships in Multi-task Models](https://research.google/pubs/learned-task-relationships-in-multi-task-models/) | Paper | Study transfer among recommendation surfaces; evaluate distinct heads for notification and inbox utility. |
| REC-04 | P1 | Both | [TensorFlow Recommenders](https://github.com/tensorflow/recommenders) | Repository | Build offline two-tower retrieval and multi-objective ranking benchmarks; not a mandatory production dependency. |
| REC-05 | P0 | Both | [LightGBM](https://github.com/lightgbm-org/LightGBM) | Repository | Strong non-neural ranking/classification baseline using permitted features; compare to heuristic scoring and Jev. |
| REC-06 | P1 | Both | [Sentence-BERT (2019)](https://arxiv.org/abs/1908.10084) | Paper | Semantic embeddings for topic/event matching, duplicate candidate retrieval and scoped context search. |
| REC-07 | P1 | Both | [Sentence Transformers](https://github.com/huggingface/sentence-transformers) | Repository | Compare multilingual bi-encoders and cross-encoders with lexical matching; test domain shift and compute cost. |
| REC-08 | P1 | Both | [HNSW approximate nearest neighbors](https://arxiv.org/abs/1603.09320) | Paper | Study ANN recall/latency trade-offs; test authorization filtering before returning results. |
| REC-09 | P1 | Both | [ColBERT](https://github.com/stanford-futuredata/ColBERT) | Repository | Late-interaction retrieval comparison for future scoped search; measure index size and cost against simpler baselines. |
| REC-10 | P1 | Both | [BEIR](https://arxiv.org/abs/2104.08663) | Paper | Reference methodology for heterogeneous retrieval testing. Build a distinct task-specific benchmark; check dataset licenses before use. |
| REC-11 | P1 | Both | [RapidFuzz](https://github.com/rapidfuzz/RapidFuzz) | Repository | Cheap lexical near-duplicate baseline for edited/repeated announcements; benchmark equivalence to a Java implementation. |

## 04 — Event understanding, temporal intelligence and AI decisions

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| AI-01 | P0 | Both | [TypeSafe Jev documentation](https://docs.typesafe.ai/introduction) | Vendor documentation | Define narrow structured outputs for relevance, urgency, actionability, event type and abstention. Measure schema errors, cost, latency, accuracy and retention before provider selection. |
| AI-02 | P1 | Both | [TypeSafe — Introducing System One Models and Jev](https://typesafe.ai/blog/introducing-system-one-models-and-jev) | Vendor research | Understand provider's design intent; speed and efficiency claims are vendor claims, not our measured results. |
| AI-03 | P0 | Both | [On Calibration of Modern Neural Networks (2017)](https://arxiv.org/abs/1706.04599) | Paper | Reliability diagrams, temperature scaling and uncertainty evaluation; confidence is not automatically a calibrated probability. |
| AI-04 | P1 | Both | [River online ML](https://github.com/online-ml/river) | Repository | Explore bounded event-rate anomaly detection, drift and streaming statistics on synthetic data or approved native datasets. No external bot training on API message content without express permission. |
| AI-05 | P1 | Both | [Retrieval-Augmented Generation (2020)](https://arxiv.org/abs/2005.11401) | Paper | Generate optional evidence-backed explanations and digests from authorized context; require source links and verify deletion propagation. |
| AI-06 | P1 | Both | [SHAP — A Unified Approach to Interpreting Model Predictions](https://arxiv.org/abs/1705.07874) | Paper | Offline feature attribution for supported models; user-facing explanations should cite concrete evidence, not imply causality. |
| AI-07 | P2 | Native | [Deep Reinforcement Learning from Human Preferences](https://arxiv.org/abs/1706.03741) | Paper | Longer-term preference research; use only authorized training data, and never manipulate push notifications for exploration. |
| AI-08 | P2 | Both | [DSPy](https://github.com/stanfordnlp/dspy) | Repository | Evaluate typed model pipelines and reproducible prompt/program optimization on synthetic or otherwise permitted data. |
| AI-09 | P1 | Both | [Prompt flow](https://github.com/microsoft/promptflow) | Repository | Reference for comparing inference variants and tracking evaluations; not a required runtime dependency. |

## 05 — Authorization, privacy, security and governance

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| SEC-01 | P0 | Both | [Google Zanzibar (2019)](https://research.google/pubs/zanzibar-googles-consistent-global-authorization-system/) | Paper | Consistent relationship-based access checks, permission revision and stale-read risks; model revocation and read-after-change tests. |
| SEC-02 | P1 | Both | [OpenFGA](https://github.com/openfga/openfga) | Repository | Reference for relationship authorization tests and policy models; never substitute a stale local mirror for Discord's authoritative access. |
| SEC-03 | P1 | Both | [SpiceDB](https://github.com/authzed/spicedb) | Repository | Evaluate consistency-aware authorization tokens and relationship lookup trade-offs; alternative to OpenFGA, not an additional required database. |
| SEC-04 | P1 | Both | [Open Policy Agent](https://github.com/open-policy-agent/opa) | Repository | Policy-as-code for deterministic scope, consent, delivery and deny rules; no model may override a denial. |
| SEC-05 | P0 | Both | [OWASP GenAI Security Project](https://owasp.org/projects/top-10-for-large-language-model-applications) | Security guidance | Threat-model prompt injection in Discord messages, sensitive data disclosure, unsafe outputs and resource exhaustion. |
| SEC-06 | P0 | Both | [NIST AI Risk Management Framework](https://www.nist.gov/itl/ai-risk-management-framework) | Framework | Govern, map, measure and manage AI risks. Create release evidence and ownership; framework adoption is not compliance certification. |

## 06 — Event streams, data infrastructure and storage

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| DATA-01 | P0 | Both | [Apache Kafka](https://github.com/apache/kafka) | Repository | Partition ordering, consumer groups, replay and retention. At-least-once processing requires downstream idempotency; do not assume end-to-end exactly-once notifications. |
| DATA-02 | P1 | Native | [Apache Flink — Event time and watermarks](https://nightlies.apache.org/flink/flink-docs-stable/docs/dev/datastream/event-time/generating_watermarks/) | Documentation | Windowed event significance, late replies, edited deadlines, state expiry and continuous rescoring. |
| DATA-03 | P1 | Bot | [Debezium](https://github.com/debezium/debezium) | Repository | Evaluate CDC/outbox patterns as scale grows. MVP may use a transactional outbox poller; native integration depends on Discord's actual interfaces. |
| DATA-04 | P1 | Both | [pgvector](https://github.com/pgvector/pgvector) | Repository | POC semantic retrieval in PostgreSQL; benchmark filter selectivity, recall and retention/deletion against lexical search. |
| DATA-05 | P1 | Native | [ScyllaDB](https://github.com/scylladb/scylladb) | Repository | Study partition-key and workload trade-offs for native-scale derived event storage, not a mandate to replace the bot's PostgreSQL. |
| DATA-06 | P1 | Both | [Elasticsearch](https://github.com/elastic/elasticsearch) | Repository | Lexical and hybrid search reference; check deployment licensing, scoped filters and deletion consistency. |
| DATA-07 | P2 | Native | [Feast](https://github.com/feast-dev/feast) | Repository | Feature registry, freshness and offline/online consistency; adopt only if model operational complexity requires it. |
| DATA-08 | P2 | Both | [Apache Pinot](https://github.com/apache/pinot) | Repository | Candidate for aggregate event, latency, notification and experimentation analytics at scale. Not a store for unauthorized raw messages or individual profiling. |
| DATA-09 | P2 | Both | [Dapr](https://github.com/dapr/dapr) | Repository | Reference for portable service interaction, pub/sub and workflows. Avoid a new runtime until justified. |

## 07 — Java bot, notification delivery and engineering reliability

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| ENG-01 | P0 | Bot | [JDA](https://github.com/discord-jda/JDA) | Repository | Java Gateway and REST integration, interaction events, sharding, reconnection and rate limits. Verify supported intents and pin dependency versions. |
| ENG-02 | P0 | Bot | [Spring Modulith](https://spring.io/projects/spring-modulith/) | Documentation | Validate module boundaries, domain events and modular integration tests before splitting into microservices. |
| ENG-03 | P1 | Both | [Novu](https://github.com/novuhq/novu) | Repository | Reference for notification inbox, workflows, preferences and multichannel delivery; not a required vendor. |
| ENG-04 | P0 | Both | [Google Site Reliability Engineering](https://sre.google/sre-book/table-of-contents/) | Book | Define SLOs, error budgets, overload controls, incident response and capacity planning. |
| ENG-05 | P0 | Both | [Google SRE Workbook — Alerting on SLOs](https://sre.google/workbook/alerting-on-slos/) | Book chapter | Use multi-window burn-rate alerting and suppression for service reliability; distinguish operational alerts from user notifications. |
| ENG-06 | P0 | Both | [AWS Builders Library — Timeouts, retries and backoff with jitter](https://aws.amazon.com/builders-library/timeouts-retries-and-backoff-with-jitter/) | Engineering article | Bound model and REST retries; implement timeout budgets, jitter, idempotency and retry amplification tests. |
| ENG-07 | P0 | Both | [OpenTelemetry](https://opentelemetry.io/docs/) | Documentation | Trace events through ingestion, inference, ranking and delivery without including sensitive message content in telemetry. |
| ENG-08 | P0 | Bot | [Testcontainers Java](https://github.com/testcontainers/testcontainers-java) | Repository | Integration test database migrations, outbox, cache invalidation and replay in realistic disposable services. |
| ENG-09 | P1 | Both | [Grafana k6](https://github.com/grafana/k6) | Repository | Benchmark APIs, synthetic event load, websocket sessions, hot partitions and p95/p99 delivery latency; never load-test Discord public endpoints without authorization. |
| ENG-10 | P1 | Both | [Jepsen](https://github.com/jepsen-io/jepsen) | Repository | Reference for fault injection and distributed consistency verification; test duplicate deliveries, stale authorization and partition recovery. |

## 08 — Product research, human-AI interaction and experimentation

| ID | Priority | Track | Reference | Type | Project application and research question |
|---|---|---|---|---|---|
| PROD-01 | P0 | Both | [Slack — Guide to AI features](https://slack.com/help/articles/25076892548883-Guide-to-AI-features-in-Slack) | Product documentation | Compare communication catch-up, summaries and search with our proactive, permission-scoped need-to-know inbox. Recheck plan availability when writing competitive matrix. |
| PROD-02 | P1 | Both | [Microsoft Teams — Copilot meeting catch-up](https://support.microsoft.com/en-us/teams/copilot/catch-up-on-meetings-with-microsoft-365-copilot-in-teams) | Product documentation | Compare meeting recap and action retrieval; do not conflate enterprise meeting intelligence with community-wide notification relevance. |
| PROD-03 | P0 | Both | [Microsoft Research — Guidelines for Human-AI Interaction (2019)](https://www.microsoft.com/en-us/research/publication/guidelines-for-human-ai-interaction/) | Paper | Design understandable reasons, correction, dismissal, explicit controls, calibrated expectations and graceful failure. |
| PROD-04 | P0 | Both | [Microsoft Experimentation Platform](https://www.microsoft.com/en-us/research/group/experimentation-platform-exp/) | Research program | Study trustworthy experiments, guardrails and hypothesis testing; account for spillover across guild members and avoid unsafe push experiments. |

## 09 — X deep-dive work plan

| Workstream | Code areas to inspect | Deliverable |
|---|---|---|
| Modern retrieval | XAI-01/02: Thunder, Phoenix retrieval, candidate sources | Candidate-provider interface; exact topic/keyword baseline vs two-tower ANN; recall@K, latency and memory benchmark |
| Modern ranking | XAI-01/02: Home Mixer, Phoenix ranking, scoring and filters | Feature and objective matrix; compare rules, LightGBM and structured model signals |
| Content intelligence | XAI-01: Grox and documented content features | Scoped event-type taxonomy and cheap feature extraction; no unsupported claim that model outputs equal importance |
| Historical ranking | XAI-03/05: Product Mixer, heavy ranker, user-signal service and visibility components | Pipeline contract comparison and permission-first candidate flow |
| Notifications | XAI-04: sources, candidate hydration, scoring, eligibility, selection and delivery | Notification policy ADR, per-user explicit delivery controls, dedup/fatigue experiments |
| Graph retrieval | XAI-06/07: community representation, traversal, incremental updates | Native-only authorized community retrieval design; synthetic graph experiments |
| Reproducibility | XAI-01–07: licenses, pinned commits, configuration, test fixtures, missing internal dependencies | File-by-file evidence map and benchmark reproducibility record |

Do not interpret this work plan as a completed inspection of every nested source file. The public repos are different generations; preserve their provenance separately. Review licensing before copying code; prefer original Java interfaces and independently implemented behavior.

## 10 — Research-to-report traceability

| Report topic (original index) | Reference IDs |
|---|---|
| Market, competition, X research (7–10) | PROD-01–04, XAI-01–08 |
| System boundary and components (26–42) | DIS-01–12, REC-01–05, AI-01–03, ENG-01–03 |
| Data, event architecture, flows (43–68) | DATA-01–09, DIS-01–08, SEC-01–04 |
| Service contracts, low-level design and algorithms (69–77) | XAI-01–07, REC-01–11, ENG-01–02 |
| ML, personalization and graph (78–89) | REC-01–11, AI-01–09, XAI-06–07, DIS-09 |
| Security and reliability (90–97) | SEC-01–06, DIS-09–13, ENG-04–08, ENG-10 |
| Real-time, scale, cost and observability (98–113) | DIS-01–08, DATA-01–09, ENG-04–09 |
| Testing and DevOps (114–122) | ENG-04–10, AI-03, REC-10 |
| MVP, production and UX (123–133) | DIS-07–12, ENG-01–03, PROD-01–04 |
| Governance, accuracy and experiments (134–143) | SEC-05–06, AI-03, REC-10, PROD-03–04 |
| Business, risks and approval (144–196) | All applicable evidence; new primary user and cost studies required |

## 11 — Required experiments and acceptance evidence

These are proposed experiments, not achieved results. Publish datasets, versioned configuration, statistical uncertainty and negative findings where licensing/privacy allow.

| Experiment | Baseline / comparison | Evidence required |
|---|---|---|
| E01 Need-to-know event classification | Keyword/rule vs lexical model vs Jev vs other classifier | Per-event precision, recall, macro-F1, calibrated probability, abstention, multilingual slices, cost and latency |
| E02 Candidate retrieval | Exact explicit rules vs lexical vs vector retrieval | Recall@K on eligible events, candidate count, p95 latency, unauthorized exposure count |
| E03 Ranking | Recency, rule weights, LightGBM and multi-objective ranker | nDCG@K, actionable-event recall, top-K precision, cost per useful item, explicit preference compliance |
| E04 Exceptional event lifecycle | Static score vs windowed rescoring | Detection lag, edit/delete correctness, false alarms on reaction spikes, missed deadlines |
| E05 Notification policy | All matching events vs dedup/digest/fatigue controls | Useful alerts, false positives, urgent misses, dismissals, notification volume and reported interruptions |
| E06 Permission revocation | Concurrent role/thread changes, cache outage, source deletion, retries | No unauthorized disclosures in tested cases, stale-decision suppression, bounded revocation lag, read-time checks |
| E07 Event processing | Duplicate/reordered events, burst, disconnect and consumer crash | Idempotency, reconciliation, queue lag, recovery time, no regression to core messaging |
| E08 Inference economics | Rules-only vs selective inference vs always-infer (synthetic replay) | Requests per event, candidate fanout, unit cost, p95/p99 latency, quality delta, outage fallback |
| E09 Product discovery | Existing Discord controls vs explicit attention profile prototype | User interviews, diary study, task completion, self-reported missed information, time saved and willingness to opt in |
| E10 Governance and abuse | Injection, sensitive content, retention and deletion scenarios | Red-team results, data-flow review, threat model, privacy sign-off, platform-policy review and rollback exercise |

Initial dataset: hand-authored synthetic meetings, hackathons, deadlines, incidents, tasks, announcements, corrections, jokes, multilingual events and adversarial messages. Include authorization matrices, thread visibility, ambiguous time references, contradictory updates, and gold labels. Avoid scraping and unapproved API-data training. Determine human labeling agreement and time/guild split strategy. For real evaluation, use an approved protocol, minimize data and obtain required approvals.

Cost model inputs: committed source-event rate, cheap-filter pass rate, candidate count distribution, inference routing rate, provider/model price, retention, replication, egress, and peak/average ratio. No claim of Discord-scale throughput or ROI without measured workload assumptions and sensitivity analysis.

## 12 — Open research gaps / next library expansion

- Locate primary literature on first-story detection, burst detection, temporal point processes, notification interruption and attention management, cost-sensitive ranking, contextual bandits, and counterfactual evaluation; read and benchmark before adding implementation claims.
- Complete Discord permission/interaction/REST and developer terms section-by-section review, including external inference subprocessors, retention and consent. Obtain clarification on uncertain use cases.
- Compare open-source chat architecture (Matrix, Mattermost, Zulip), search and vector systems, notification frameworks, feature stores, and model-serving alternatives; add exact source versions and trade-off matrices.
- Add precise statistical references for power analysis, experimentation spillover, calibration metrics, selection bias, and human-label agreement.
- Run file-level X repository audit and a reproducible minimal retrieval/ranking/notification prototype.
- Validate current Discord product roadmap and adjacent competitors through official release notes; market size and adoption forecasts need dated primary evidence and interviews.
- Add software supply-chain security, SBOM/license checks, IaC, deployment and resource-cost references after architecture selection.
- Record accessibility, internationalization, regulatory applicability, retention, minors' safety and regional deployment decisions with qualified review.

**Release standard:** a defensible proposal contains verified facts, explicitly labeled assumptions, repeatable experiments, a working permission-safe POC, an honest cost model, a clear go/no-go decision and traceability from user requirements to tests. A long reference list does not establish novelty, production readiness, or guarantee acceptance by Discord.


## 13 — Project Phoenix and performance-first engineering

Added 2026-11-26. See [native performance architecture](../architecture/phoenix-native-performance.md) and [external bot delivery plan](../architecture/bot-mvp-delivery.md). Public Phoenix architecture does not establish an exact integration interface or a production rollout. References are research inputs; runtime benchmark and dependency/license review remain pending.

| ID | Priority | Track | Reference | Type | Application |
|---|---|---|---|---|---|
| PHX-01 | P0 | Native | [Discord — Supercharging Discord Mobile](https://discord.com/blog/supercharging-discord-mobile-our-journey-to-a-faster-app) | Official engineering | Shared Rust stores/communication and mobile performance direction. |
| PHX-02 | P0 | Native | [Rebuilding Discord in Rust — Project Phoenix](https://www.youtube.com/watch?v=zgdPbgWaobQ) | Public demonstration | Client architecture direction; distinguish prototype from rollout. |
| PHX-03 | P0 | Native | [InfoQ — Discord Rust rewrite](https://www.infoq.com/news/2026/11/discord-rust-rewrite-gpui-zed/) | Secondary reporting | GPUI desktop, native mobile views and shared application core. |
| PHX-04 | P1 | Native | [Zed GPUI](https://github.com/zed-industries/zed/tree/main/crates/gpui) | Repository | Rendering and state integration reference, not mandatory new UI framework. |
| PHX-05 | P1 | Native | [Mozilla UniFFI](https://github.com/mozilla/uniffi-rs) | Repository | Kotlin/Swift bindings; not evidence Discord uses this library. |
| PHX-06 | P0 | Both | [Tokio](https://github.com/tokio-rs/tokio) | Repository | Async concurrency, bounded work and cancellation. |
| PHX-07 | P0 | Both | [Cargo profiles](https://doc.rust-lang.org/cargo/reference/profiles.html) | Official documentation | Benchmark LTO, stripping and optimization levels; preserve private debug symbols. |
| PHX-08 | P1 | Bot | [Twilight](https://github.com/twilight-rs/twilight) | Repository | Rust bot runtime challenger with modular gateway and REST SDK. |
| PHX-09 | P1 | Bot | [Serenity](https://serenity-rs.github.io/) | Documentation | Alternative Rust SDK; compare only if Twilight unsuitable. |
| PHX-10 | P0 | Native | [Android Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview) | Official documentation | Physical device startup/scroll benchmarks and baseline comparisons. |
| PHX-11 | P0 | Bot | [Discord updated app data-access requirements](https://discord.com/blog/updated-requirements-to-how-apps-access-data-in-servers) | Official policy announcement | Verify privileged intent eligibility before ambient event ingestion. |
