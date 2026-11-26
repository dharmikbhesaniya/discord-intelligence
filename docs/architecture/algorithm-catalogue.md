# Algorithm research catalogue

Recovered from [chat1.txt](../chatGPT/chat1.txt). Original proposed candidates A01–J10, not implemented or empirically validated. X-inspired retrieval, graph, ranking and delivery methods must be adapted to authorization and need-to-know utility; exact public research claims require validation. Use the [shared design](shared-intelligence.md) for execution order and safeguards.

3. Master algorithm catalogue
The following 100 algorithm candidates form a proposed research and implementation catalogue. Some are inspired directly by X, while others are necessary adaptations for Discord's communication and privacy requirements.


## A. Content Intelligence Algorithms

ID

Algorithm

Purpose


### A01

Semantic Message Classification

Understand message meaning


### A02

Multi-label Event Classification

Assign multiple event categories


### A03

Named Entity Recognition

Identify people, projects and technologies


### A04

Semantic Role Labeling

Identify who did what


### A05

Action Item Extraction

Detect tasks and responsibilities


### A06

Temporal Expression Extraction

Understand deadlines and schedules


### A07

Intent Classification

Identify announcements, requests and questions


### A08

Urgency Detection

Estimate time sensitivity


### A09

Conversation Context Reconstruction

Understand surrounding messages


### A10

Multimodal Content Classification

Understand images and attachments

How we customize this for Discord
X generally recommends independently published posts. Discord frequently contains fragmented conversations.

For example:

Message 1: We are planning something big.
Message 2: Finally got approval.
Message 3: Registration opens Friday.
Message 4: Only 100 participants.
Message 5: Here's the link.
Independently, these messages provide incomplete information.

Our algorithm must combine them into:

{
  "event_type": "OPPORTUNITY",
  "registration_opens": "Friday",
  "capacity": 100,
  "source_messages": 5,
  "action_required": true
}

Therefore, Discord needs conversation-level event extraction, not just individual-message classification.


## B. User Intelligence Algorithms

ID

Algorithm

Purpose


### B01

Explicit Preference Modeling

Understand configured interests


### B02

Implicit Interest Inference

Learn from permitted behavior


### B03

Time-decayed Affinity

Reduce stale interests


### B04

Sequential Behavior Modeling

Understand recent user activities


### B05

Long-term Interest Embedding

Represent persistent interests


### B06

Short-term Intent Embedding

Represent immediate interests


### B07

Negative Preference Learning

Understand unwanted information


### B08

Preference Drift Detection

Detect changing interests


### B09

Cold-start Personalization

Handle users without sufficient history


### B10

Multi-interest Representation

Maintain independent interest profiles

Important specialization: Multi-interest representation
A single user embedding is potentially insufficient.

A person may independently care about:

User interest profile

Illustrative
Backend engineering

96

Cloud infrastructure

91

AI engineering

88

Hackathons

82

Career opportunities

76

Open source

73

Gaming

32

Instead of averaging all interests into one vector, maintain multiple interest representations.

U
=
{
u
1
,
u
2
,
…
,
u
k
}
U={u 
1
​
 ,u 
2
​
 ,…,u 
k
​
 }
When an event arrives:

R
(
U
,
E
)
=
max
⁡
i
sim
⁡
(
u
i
,
e
)
R(U,E)= 
i
max
​
 sim(u 
i
​
 ,e)
This allows an exceptional hackathon announcement to remain highly relevant even if the user spends most of their time discussing backend engineering.


## C. Graph Intelligence Algorithms

This area is particularly inspired by X's RealGraph, SimClusters, TwHIN and graph-feature-service. 

GitHub

ID

Algorithm

Purpose


### C01

Weighted Interaction Graph

Model relationship strength


### C02

Personalized PageRank

Discover indirectly relevant entities


### C03

Random Walk Retrieval

Explore relationship networks


### C04

Community Detection

Discover natural user communities


### C05

SimClusters-inspired Embeddings

Represent overlapping communities


### C06

Heterogeneous Graph Embeddings

Connect different entity types


### C07

Common Neighbor Similarity

Discover shared relationships


### C08

Graph-based Social Proof

Evaluate relevant community response


### C09

Temporal Graph Modeling

Understand evolving relationships


### C10

Graph-based Candidate Expansion

Discover indirect candidates

Our equivalent of RealGraph

Proposed heterogeneous Discord relationship graph. Edge weights are illustrative.
Unlike X, our graph should include relationships between users, servers, channels, events, topics, projects, roles and conversations.

The graph must not become an alternative authorization system. A strong relationship never grants permission to access private content.


## D. Candidate Retrieval Algorithms

ID

Algorithm

Purpose


### D01

Two-Tower Neural Retrieval

Match events and user interests


### D02

HNSW ANN Retrieval

Fast vector similarity search


### D03

Inverted Index Retrieval

Locate keyword and rule matches


### D04

Boolean Bitmap Intersection

Efficient permission-scoped filtering


### D05

Multi-source Candidate Generation

Combine retrieval approaches


### D06

Recent-event Retrieval

Discover fresh events


### D07

Cohort-based Retrieval

Discover community-relevant events


### D08

Rule-indexed Retrieval

Resolve explicit user preferences


### D09

Reciprocal Rank Fusion

Merge independent retrieval rankings


### D10

Adaptive Candidate Budgeting

Control processing volume

Phoenix-inspired bidirectional retrieval
X's Phoenix architecture provides a useful foundation for neural retrieval. Our system needs to support both directions.

Pull retrieval

User profile
Event index
Relevant events
Intelligence feed
Push retrieval

Significant event
Eligible user index
Relevant recipients
Proactive notification
This bidirectional capability is fundamental to our proposed system.


## E. Exceptional Event Detection Algorithms

This is the subsystem inspired by your Piyush Garg notification example.

ID

Algorithm

Purpose


### E01

Engagement Velocity Detection

Identify rapidly growing attention


### E02

Engagement Acceleration

Detect increasing momentum


### E03

Robust Statistical Anomaly Detection

Recognize abnormal activity


### E04

Exponentially Weighted Moving Average

Maintain changing baselines


### E05

CUSUM Change Detection

Detect persistent behavioral shifts


### E06

Semantic Novelty Detection

Identify unusual information


### E07

Event Burst Detection

Detect sudden discussion growth


### E08

Cross-channel Event Propagation

Recognize related discussions


### E09

Audience-impact Estimation

Estimate relevant audience significance


### E10

Continuous Event Rescoring

Update importance with new evidence

Why multiple detection algorithms are necessary

One model cannot reliably distinguish all three cases.

A deadline may be important before anyone reacts. A vulnerability discussion may become important after confirmation. A meme may temporarily become popular without containing useful information.

Our Exceptional Event Engine must recognize these independently.


## F. Ranking and Scoring Algorithms

ID

Algorithm

Purpose


### F01

Deterministic Rule Scoring

Evaluate explicit rules


### F02

Logistic Regression Ranker

Establish an interpretable baseline


### F03

Gradient-boosted Tree Ranker

Efficient nonlinear ranking


### F04

LambdaMART

Optimize candidate ordering


### F05

Multi-task Neural Ranker

Predict multiple user outcomes


### F06

Transformer Cross-encoder

Deep contextual relevance


### F07

Expected Information Utility

Estimate actual user benefit


### F08

Miss-cost Estimation

Model the consequence of missing information


### F09

Probability Calibration

Improve prediction reliability


### F10

Uncertainty-aware Ranking

Handle ambiguous events

X-inspired multi-task ranking
Instead of asking one model to produce an arbitrary importance score, predict separate outcomes.

Prediction head

Question

Usefulness

Will this information benefit the user?

Actionability

Can the user take meaningful action?

Urgency

Does the user need to know immediately?

Regretted miss

Would the user regret missing it?

Novelty

Is this genuinely new information?

Redundancy

Does the user already know it?

Dismissal

Is the notification likely unwanted?

Interruption cost

Would delivery disrupt the user unnecessarily?

The final decision becomes an expected-utility problem rather than a popularity contest.

U
(
u
,
e
)
=
∑
i
w
i
P
(
y
i
∣
u
,
e
)
−
C
(
u
,
e
)
U(u,e)= 
i
∑
​
 w 
i
​
 P(y 
i
​
 ∣u,e)−C(u,e)
Where the predicted outcomes, weights and delivery costs are independently configurable and measurable.


## G. Filtering and Trust Algorithms

ID

Algorithm

Purpose


### G01

Authorization-aware Candidate Filtering

Prevent unauthorized retrieval


### G02

Rule Precedence Resolution

Resolve conflicting preferences


### G03

Source Eligibility Filtering

Respect user exclusions


### G04

Spam Classification

Reject unsolicited noise


### G05

Coordinated Manipulation Detection

Detect artificial engagement


### G06

Source Credibility Estimation

Assess evidence reliability


### G07

Context Authorization Intersection

Prevent cross-channel leakage


### G08

Message Invalidation

Handle deleted or edited messages


### G09

Permission-cache Invalidation

Handle permission changes


### G10

Final Delivery Authorization

Prevent stale-access delivery

Special treatment for authorization
The user must not receive information from a channel they cannot access, even indirectly through a summary generated using multiple sources.

For example:

Source A — Public channel
Source B — Private channel
Source C — Restricted thread
If an intelligence event uses all three sources, we cannot expose the complete summary to someone who only has access to Source A.

We must either reconstruct an authorized subset of the event or suppress the derived output entirely.

This is significantly more complicated than public social media recommendation filtering.


## H. Event Deduplication and Mixing Algorithms

ID

Algorithm

Purpose


### H01

Exact Fingerprint Deduplication

Remove identical events


### H02

SimHash Near-duplicate Detection

Find similar text


### H03

MinHash/LSH Similarity

Detect overlapping content


### H04

Semantic Event Clustering

Merge related messages


### H05

Temporal Event Clustering

Combine events within time windows


### H06

Maximal Marginal Relevance

Balance relevance and diversity


### H07

Category-aware Mixing

Prevent one topic dominating


### H08

Source-aware Diversity

Balance servers and channels


### H09

Novel Information Detection

Identify material updates


### H10

Lifecycle-aware Notification Deduplication

Prevent repeated interruption

Maximal Marginal Relevance
Suppose we have 20 highly ranked events, but 15 are discussing the same software release.

We can use an MMR-style selection policy.

M
M
R
(
e
)
=
λ
R
(
e
,
u
)
−
(
1
−
λ
)
max
⁡
s
∈
S
sim
⁡
(
e
,
s
)
MMR(e)=λR(e,u)−(1−λ) 
s∈S
max
​
 sim(e,s)
Where 
S
S contains events already selected.

This balances personal relevance with redundancy. Critical events must be protected from inappropriate diversity penalties.


## I. Notification Delivery Algorithms

ID

Algorithm

Purpose


### I01

Personalized Notification Budget

Limit notification volume


### I02

Token Bucket Rate Limiting

Control delivery bursts


### I03

Notification Fatigue Estimation

Prevent interruption overload


### I04

Time-to-event Scheduling

Notify before important deadlines


### I05

Send-time Optimization

Select suitable delivery timing


### I06

Delivery-channel Selection

Choose push, inbox or digest


### I07

Priority Queue Scheduling

Deliver important events first


### I08

Notification Coalescing

Combine related notifications


### I09

Escalation Detection

Notify when importance increases


### I10

Expected Utility Delivery Policy

Decide whether interruption is justified

A highly relevant message does not necessarily require an immediate mobile notification.

We should distinguish information selection from interruption selection.


## J. Continuous Learning Algorithms

ID

Algorithm

Purpose


### J01

Online Affinity Updates

Adapt behavioral preferences


### J02

Incremental Feature Aggregation

Maintain real-time features


### J03

Contextual Bandits

Evaluate safe recommendation alternatives


### J04

Controlled Exploration

Discover uncertain interests


### J05

Hard-negative Mining

Improve ranking discrimination


### J06

Counterfactual Evaluation

Reduce selection bias


### J07

Inverse Propensity Scoring

Correct exposure-related bias


### J08

Model Drift Detection

Detect performance degradation


### J09

Active Learning

Select useful labeling examples


### J10

Feedback-driven Rule Suggestions

Recommend preference adjustments

Controlled exploration should normally happen in the intelligence inbox rather than through unsolicited push notifications.

We cannot experiment with access permissions or deliberately suppress critical information just to collect training data.

