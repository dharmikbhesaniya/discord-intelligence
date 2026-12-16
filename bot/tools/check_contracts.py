#!/usr/bin/env python3
"""Check every M0 contract artifact. Standard library only.

    python3 bot/tools/check_contracts.py

Checks:
  1. All JSON parses; schemas validate the golden cases and data built from the corpus.
  2. Policy and lexicons are consistent (weights sum to 1, every event type has a prior, topics exist).
  3. A reference implementation of the decision table (docs/plan/README.md section 4)
     reproduces every golden decision case exactly.
  4. Corpus labels are consistent with the fixture guild (need_to_know never includes
     someone who is not opted in, cannot view the channel, or wrote the message).
Exit code 0 = all checks passed, 1 = at least one failure.
"""
import json
import re
import sys
import uuid
from collections import Counter
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "contracts"
failures = []


def fail(msg):
    failures.append(msg)


def load(rel):
    return json.loads((ROOT / rel).read_text())


# ---------------------------------------------------------------- 1. schema subset validator

SCHEMAS = {p.name: json.loads(p.read_text()) for p in (ROOT / "schemas").glob("*.json")}
TYPES = {"object": dict, "array": list, "string": str, "boolean": bool, "null": type(None)}


def resolve(ref, current):
    file, _, pointer = ref.partition("#")
    doc = SCHEMAS[file] if file else current
    node = doc
    for part in [p for p in pointer.split("/") if p]:
        node = node[part]
    return node, doc


def type_ok(value, t):
    if t == "integer":
        return isinstance(value, int) and not isinstance(value, bool)
    if t == "number":
        return isinstance(value, (int, float)) and not isinstance(value, bool)
    return isinstance(value, TYPES[t])


def validate(value, schema, doc, path="$"):
    errs = []
    if "$ref" in schema:
        target, tdoc = resolve(schema["$ref"], doc)
        return validate(value, target, tdoc, path)
    if "oneOf" in schema:
        matches = sum(1 for s in schema["oneOf"] if not validate(value, s, doc, path))
        if matches != 1:
            errs.append(f"{path}: matches {matches} of oneOf")
        return errs
    if "type" in schema:
        types = schema["type"] if isinstance(schema["type"], list) else [schema["type"]]
        if not any(type_ok(value, t) for t in types):
            return [f"{path}: expected {types}, got {type(value).__name__}"]
    if "const" in schema and value != schema["const"]:
        errs.append(f"{path}: expected const {schema['const']!r}")
    if "enum" in schema and value not in schema["enum"]:
        errs.append(f"{path}: {value!r} not in enum")
    if isinstance(value, str):
        if "pattern" in schema and not re.search(schema["pattern"], value):
            errs.append(f"{path}: {value!r} does not match {schema['pattern']}")
        if "maxLength" in schema and len(value) > schema["maxLength"]:
            errs.append(f"{path}: longer than {schema['maxLength']}")
    if type_ok(value, "number"):
        if "minimum" in schema and value < schema["minimum"]:
            errs.append(f"{path}: {value} < {schema['minimum']}")
        if "maximum" in schema and value > schema["maximum"]:
            errs.append(f"{path}: {value} > {schema['maximum']}")
    if isinstance(value, dict):
        props = schema.get("properties", {})
        for key in schema.get("required", []):
            if key not in value:
                errs.append(f"{path}: missing required '{key}'")
        for key, v in value.items():
            if key in props:
                errs += validate(v, props[key], doc, f"{path}.{key}")
            elif schema.get("additionalProperties") is False:
                errs.append(f"{path}: unexpected property '{key}'")
    if isinstance(value, list):
        if schema.get("uniqueItems") and len({json.dumps(v, sort_keys=True) for v in value}) != len(value):
            errs.append(f"{path}: items not unique")
        if "items" in schema:
            for i, v in enumerate(value):
                errs += validate(v, schema["items"], doc, f"{path}[{i}]")
    return errs


def check_schema(value, schema_file, label):
    for e in validate(value, SCHEMAS[schema_file], SCHEMAS[schema_file]):
        fail(f"{label}: {e}")


# ---------------------------------------------------------------- 2. policy and lexicons

policy = load("policy/policy-v1.json")
guild = load("fixtures/guild.json")
topics = load("lexicon/topics.json")["topics"]
event_types_lex = load("lexicon/event-types.json")["types"]
urgency_lex = load("lexicon/urgency.json")
templates = load("corpus/templates.json")
EVENT_TYPES = SCHEMAS["common.schema.json"]["$defs"]["eventType"]["enum"]

w = policy["weights"]
if sum(Decimal(str(v)) for v in w.values()) != 1:
    fail(f"policy: weights sum to {sum(w.values())}, expected 1")
for t in EVENT_TYPES:
    if t not in policy["significance_prior"]:
        fail(f"policy: no significance_prior for {t}")
for t in event_types_lex:
    if t not in EVENT_TYPES:
        fail(f"lexicon/event-types: unknown type {t}")
if load("lexicon/event-types.json")["default_type"] not in EVENT_TYPES:
    fail("lexicon/event-types: default_type not a valid type")
for name, terms in topics.items():
    if not terms or any(t != t.lower() for t in terms):
        fail(f"lexicon/topics: '{name}' must have lowercase terms")
for section in ("urgency", "actionability"):
    for term, v in urgency_lex[section]["terms"].items():
        if term != term.lower() or not -1 <= v <= 1:
            fail(f"lexicon/urgency: bad term {section}.{term}")

context_lex = load("lexicon/context.json")
for key in ("negators", "negator_exceptions", "injection_markers", "joke_markers", "hard_evidence", "past_markers", "live_markers", "planned_markers"):
    for term in context_lex[key]:
        if term != term.lower():
            fail(f"lexicon/context: '{term}' in {key} must be lowercase")
for key in ("injection_max_urgency", "suspected_incident_max_urgency", "past_max_urgency", "planned_max_urgency", "chatter_max_urgency"):
    if not 0 <= context_lex[key] <= 1:
        fail(f"lexicon/context: {key} must be within [0, 1]")
if not 0 <= context_lex["hypothetical_markers"]["max_urgency"] <= 1:
    fail("lexicon/context: hypothetical_markers.max_urgency must be within [0, 1]")

challenge = load("challenge/understanding-challenge.json")["cases"]
BANDS = {"LOW", "MEDIUM", "HIGH"}
if len({c["id"] for c in challenge}) != len(challenge):
    fail("challenge: duplicate case ids")
for c in challenge:
    if c["split"] not in ("tune", "holdout", "holdout2"):
        fail(f"challenge {c['id']}: unknown split {c['split']}")
    for k in ("urgency", "urgency_max", "urgency_min"):
        if k in c["expect"] and c["expect"][k] not in BANDS:
            fail(f"challenge {c['id']}: {k} must be LOW, MEDIUM or HIGH")
    for t in c["expect"].get("event_type", []):
        if t not in EVENT_TYPES:
            fail(f"challenge {c['id']}: unknown event type {t}")

for name, m in guild["members"].items():
    for role in m.get("roles", []):
        if role not in guild["roles"]:
            fail(f"fixture: member {name} has unknown role {role}")
    prof = m.get("profile")
    if prof:
        for t in prof["topics"]:
            if t not in topics:
                fail(f"fixture: {name} topic '{t}' not in lexicon")
        for ch, level in prof["channels"].items():
            if ch not in guild["channels"] or level not in policy["channel_level_relevance"]:
                fail(f"fixture: {name} channel setting {ch}={level} invalid")
        for et in prof["event_types"]:
            if et not in EVENT_TYPES:
                fail(f"fixture: {name} event type {et} invalid")
        if prof["delivery"]["mode"] not in policy["delivery_modes"]:
            fail(f"fixture: {name} delivery mode invalid")
for key, ch in guild["channels"].items():
    for role in ch["visible_to_roles"]:
        if role != "@everyone" and role not in guild["roles"]:
            fail(f"fixture: channel {key} has unknown role {role}")
for t in templates["templates"] + templates["edits"]:
    for tp in t["topics"]:
        if tp not in topics:
            fail(f"templates: {t.get('id', t.get('template'))} topic '{tp}' not in lexicon")
    if t["event_type"] not in EVENT_TYPES:
        fail(f"templates: bad event type in {t}")

# ---------------------------------------------------------------- 3. reference decision table

D = lambda x: Decimal(str(x))
THREE = Decimal("0.001")


def decide(inp):
    """Reference implementation of docs/plan/README.md section 4. Returns (outcome, score, reasons)."""
    u = {"enrollment": "OPTED_IN", "can_view": True, "rule_never": False, "rule_always": False,
         "natively_pinged": False, "skip_native_pings": True, "in_quiet_hours": False,
         "cooldown_active": False, "hourly_cap_reached": False, "delivery_mode": "IMMEDIATE", **inp["user"]}
    et, U, A, C, R, X = inp["event_type"], D(inp["U"]), D(inp["A"]), D(inp["C"]), D(inp["R"]), D(inp["X"])
    age, origin, escalation = D(inp.get("age_minutes", 0)), inp.get("origin", "LIVE"), inp.get("escalation", False)
    crit = et in policy["critical"]["event_types"] and U >= D(policy["critical"]["min_urgency"])
    reasons = []

    # Part 1 - base outcome, first match wins
    if u["enrollment"] != "OPTED_IN" or not u["can_view"]:
        return "DROP", None, ["DROP_NOT_ELIGIBLE"]
    raw = D(w["relevance"]) * R + D(w["urgency_or_actionability"]) * max(U, A) + D(w["explicit"]) * X
    score = min(max(raw, D(0)), D(1)).quantize(THREE, rounding=ROUND_HALF_UP)
    if u["rule_never"]:
        return "SUPPRESS", score, ["RULE_NEVER"]
    if u["natively_pinged"] and u["skip_native_pings"]:
        return "SUPPRESS", score, ["NATIVE_PING_DUPLICATE"]
    forced = u["rule_always"]
    if not forced and D(policy["significance_prior"][et]) <= D(policy["low_significance"]["max_significance"]):
        cap = D(policy["low_significance"]["score_cap"])
        if score > cap:
            score = cap
            reasons.append("LOW_SIGNIFICANCE_CAP")
    th = policy["thresholds"]
    if forced:
        outcome = "IMMEDIATE"; reasons.append("RULE_ALWAYS")
    elif score >= D(th["immediate"]):
        outcome = "IMMEDIATE"; reasons.append("SCORE_IMMEDIATE")
    elif score >= D(th["digest"]):
        outcome = "DIGEST"; reasons.append("SCORE_DIGEST")
    elif score >= D(th["inbox"]):
        outcome = "INBOX"; reasons.append("SCORE_INBOX")
    else:
        outcome = "SUPPRESS"; reasons.append("SCORE_SUPPRESS")

    # Part 1b - relevance floors (policy v2): lift SUPPRESS/INBOX for explicit matches, never for low-significance types
    fl = policy.get("relevance_floors")
    if fl and outcome in ("SUPPRESS", "INBOX") and D(policy["significance_prior"][et]) > D(policy["low_significance"]["max_significance"]):
        if R >= D(fl["digest_min_relevance"]) and X >= D(fl["digest_min_explicit"]):
            outcome = "DIGEST"; reasons.append("RELEVANCE_FLOOR_DIGEST")
        elif outcome == "SUPPRESS" and max(R, X) >= D(fl["inbox_min_match"]):
            outcome = "INBOX"; reasons.append("RELEVANCE_FLOOR_INBOX")

    # Part 2 - downgrades, in order, only while IMMEDIATE
    if outcome == "IMMEDIATE":
        mode = u["delivery_mode"]
        steps = [
            (C < D(policy["min_confidence_immediate"]) and not forced, "LOW_CONFIDENCE_DEFERRED"),
            (origin == "BACKFILL" or age > D(policy["backfill_max_age_minutes"]), "BACKFILL_DEFERRED"),
            (u["in_quiet_hours"] and not crit, "QUIET_HOURS_DEFERRED"),
            (u["cooldown_active"] and not escalation, "COOLDOWN_MERGED"),
            (u["hourly_cap_reached"] and not crit, "HOURLY_CAP_DEFERRED"),
            ((mode == "IMPORTANT_ONLY" and not (crit or forced)) or (mode == "DIGEST_ONLY" and not crit),
             "DELIVERY_MODE_DEFERRED"),
        ]
        for hit, code in steps:
            if hit:
                outcome = "DIGEST"; reasons.append(code)
                break

    # Part 3 - quiet mode
    if u["delivery_mode"] == "QUIET" and outcome in ("IMMEDIATE", "DIGEST"):
        outcome = "INBOX"; reasons.append("QUIET_MODE_INBOX")
    return outcome, score, reasons


dcases = load("golden/decision-cases.json")
seen_ids = set()
for case in dcases["cases"]:
    cid = case["id"]
    if cid in seen_ids:
        fail(f"{cid}: duplicate id")
    seen_ids.add(cid)
    check_schema(case, "decision-case.schema.json", cid)
    outcome, score, reasons = decide(case["input"])
    exp = case["expected"]
    if outcome != exp["outcome"]:
        fail(f"{cid}: outcome {outcome}, expected {exp['outcome']} ({case['description']})")
    if "score" in exp and (score is None or score != D(exp["score"])):
        fail(f"{cid}: score {score}, expected {exp['score']}")
    missing = [r for r in exp["reasons"] if r not in reasons]
    if missing:
        fail(f"{cid}: missing reasons {missing}, got {reasons}")
    # A Decision built from the result must satisfy the decision schema.
    i = case["input"]
    decision = {
        "schema": "decision/1", "decision_id": str(uuid.uuid5(uuid.NAMESPACE_URL, cid)),
        "event_id": str(uuid.uuid5(uuid.NAMESPACE_URL, cid + "/event")), "revision": 1,
        "user_id": guild["members"]["p-backend"]["id"], "outcome": outcome, "score": float(score or 0),
        "components": {"R": i["R"], "U": i["U"], "A": i["A"], "X": i["X"], "C": i["C"]},
        "reason_codes": reasons, "policy_version": policy["policy_version"], "model_version": "rules",
    }
    check_schema(decision, "decision.schema.json", f"{cid} decision")

covered = Counter(r for c in dcases["cases"] for r in c["expected"]["reasons"])
for code in SCHEMAS["common.schema.json"]["$defs"]["reasonCode"]["enum"]:
    if code not in covered:
        fail(f"golden decisions: reason code {code} has no case")

# ---------------------------------------------------------------- understanding cases

ucases = load("golden/understanding-cases.json")
for case in ucases["cases"]:
    check_schema(case, "understanding-case.schema.json", case["id"])
    if case["channel"] not in guild["channels"]:
        fail(f"{case['id']}: unknown channel {case['channel']}")
    for t in case["expected"]["topics"]:
        if t not in topics:
            fail(f"{case['id']}: topic '{t}' not in lexicon")
    for p in case.get("mentions_personas", []):
        if p not in guild["members"]:
            fail(f"{case['id']}: unknown persona {p}")
utypes = Counter(c["expected"]["event_type"] for c in ucases["cases"])
for t in EVENT_TYPES:
    if t not in utypes:
        fail(f"golden understanding: event type {t} has no case")

# ---------------------------------------------------------------- 4. corpus

members, channels = guild["members"], guild["channels"]


def can_view(member, channel):
    roles = channel["visible_to_roles"]
    return "@everyone" in roles or any(r in roles for r in member.get("roles", []))


rows = [json.loads(line) for line in (ROOT / "corpus" / "corpus.jsonl").read_text().splitlines()]
created, last_rev = {}, {}
for n, r in enumerate(rows, 1):
    tag = f"corpus seq {r['seq']}"
    if r["seq"] != n:
        fail(f"{tag}: seq not continuous")
    ch = channels.get(r["channel"])
    author = members.get(r["author"])
    if ch is None or author is None:
        fail(f"{tag}: unknown channel or author"); continue
    if not can_view(author, ch):
        fail(f"{tag}: author {r['author']} cannot view #{r['channel']}")
    key = r["message_key"]
    if r["op"] == "CREATE":
        if key in created:
            fail(f"{tag}: duplicate create {key}")
        created[key] = r
    else:
        if key not in created:
            fail(f"{tag}: {r['op']} before CREATE of {key}")
        elif r["revision"] <= last_rev[key]:
            fail(f"{tag}: revision did not increase")
    last_rev[key] = r["revision"]
    if r["op"] == "DELETE":
        if r["text"] is not None or r["labels"] is not None:
            fail(f"{tag}: DELETE must have no text and no labels")
    else:
        lab = r["labels"]
        for t in lab["topics"]:
            if t not in topics:
                fail(f"{tag}: topic '{t}' not in lexicon")
        for p in lab["need_to_know"]:
            m = members[p]
            if m["enrollment"] != "OPTED_IN":
                fail(f"{tag}: need_to_know includes non-opted-in {p}")
            if not can_view(m, ch):
                fail(f"{tag}: need_to_know includes {p} who cannot view #{r['channel']}")
            if p == r["author"]:
                fail(f"{tag}: need_to_know includes the author")
        if not ch["included"] and lab["need_to_know"]:
            fail(f"{tag}: excluded channel #{r['channel']} has a non-empty audience")
    # Each corpus row must convert into a valid SourceEvent.
    event = {
        "schema": "source-event/1",
        "event_id": str(uuid.uuid5(uuid.NAMESPACE_URL, f"{key}/{r['revision']}")),
        "guild_id": guild["guild"]["id"], "channel_id": ch["id"], "thread_id": None,
        "message_id": str(int(guild["guild"]["id"]) + int(key[1:])),
        "revision": r["revision"], "author_id": author["id"], "author_is_bot": False,
        "created_at": r["ts"], "origin": "LIVE", "op": r["op"], "content": r["text"],
        "reply_to_message_id": None,
        "mentions": {"users": [members[p]["id"] for p in r["mentions"]], "roles": [], "everyone": False},
        "attachments": 0, "embeds": 0,
    }
    check_schema(event, "source-event.schema.json", tag)

# ---------------------------------------------------------------- summary

ops = Counter(r["op"] for r in rows)
types = Counter(r["labels"]["event_type"] for r in rows if r["labels"])
ntk = Counter(p for r in rows if r["labels"] for p in r["labels"]["need_to_know"])
labeled = sum(1 for r in rows if r["labels"])
with_audience = sum(1 for r in rows if r["labels"] and r["labels"]["need_to_know"])
print(f"schemas: {len(SCHEMAS)} | decision cases: {len(dcases['cases'])} | understanding cases: {len(ucases['cases'])}")
print(f"corpus: {len(rows)} rows {dict(ops)} | rows with someone who needs to know: {with_audience}/{labeled}")
print("event types:", ", ".join(f"{k} {v}" for k, v in types.most_common()))
print("need-to-know per persona:", ", ".join(f"{k} {v}" for k, v in sorted(ntk.items())))
if failures:
    print(f"\nFAILED: {len(failures)} problem(s)")
    for f in failures:
        print("  -", f)
    sys.exit(1)
print("\nALL CHECKS PASSED")
