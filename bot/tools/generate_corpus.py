#!/usr/bin/env python3
"""Generate the synthetic labeled corpus from hand-written templates.

Deterministic: the same seed and inputs always produce the same corpus.jsonl.
Standard library only. Run from anywhere:

    python3 bot/tools/generate_corpus.py

Labels come from the templates (the author's intent). The generator only
filters the audience: a persona is kept in `need_to_know` only if it is
opted in, can view the channel, the channel is included, and it is not the
author of the message.
"""
import json
import random
import re
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "contracts"
SEED = 20261207
CREATES = 960
EDITS = 25
DELETES = 15
START = datetime(2026, 12, 7, 8, 0, tzinfo=timezone.utc)


def load(rel):
    return json.loads((ROOT / rel).read_text())


def can_view(member, channel):
    roles = channel["visible_to_roles"]
    return "@everyone" in roles or any(r in roles for r in member.get("roles", []))


def fill(text, slots, rng, chosen):
    def repl(m):
        key = m.group(1)
        if key == "mention":
            return chosen["mention"]
        if key not in chosen:
            chosen[key] = rng.choice(slots[key])
        return chosen[key]
    return re.sub(r"\{(\w+)\}", repl, text)


def audience_for(names, members, channel, author):
    if not channel["included"]:
        return []
    keep = []
    for name in names:
        m = members[name]
        if m["enrollment"] == "OPTED_IN" and can_view(m, channel) and name != author and name not in keep:
            keep.append(name)
    return sorted(keep)


def labels(src, audience, template_id):
    return {
        "event_type": src["event_type"],
        "topics": src["topics"],
        "urgency": src["urgency"],
        "actionability": src["actionability"],
        "need_to_know": audience,
        "template": template_id,
    }


def main():
    guild = load("fixtures/guild.json")
    tpl = load("corpus/templates.json")
    members, channels, slots = guild["members"], guild["channels"], tpl["slots"]
    templates = tpl["templates"]
    edits_by_template = {e["template"]: e for e in tpl["edits"]}
    rng = random.Random(SEED)

    creates = []
    ts = START
    weights = [t["weight"] for t in templates]
    for i in range(1, CREATES + 1):
        t = rng.choices(templates, weights=weights)[0]
        ch_key = rng.choice(t["channels"])
        channel = channels[ch_key]
        chosen = {}
        mentioned = []
        if "mention" in t:
            options = [p for p in t["mention"] if can_view(members[p], channel)]
            chosen["mention"] = rng.choice(options)
            mentioned = [chosen["mention"]]
        text = fill(t["text"], slots, rng, chosen)
        authors = [n for n, m in members.items() if can_view(m, channel) and n not in mentioned]
        author = rng.choice(sorted(authors))
        ts += timedelta(minutes=rng.randint(1, 12))
        aud = audience_for(t["audience"] + mentioned, members, channel, author)
        creates.append({
            "op": "CREATE", "message_key": f"m{i:04d}", "revision": 1,
            "ts": ts.isoformat().replace("+00:00", "Z"), "channel": ch_key, "author": author,
            "text": text, "mentions": mentioned, "slots": chosen,
            "labels": labels(t, aud, t["id"]),
        })

    ops = []
    editable = [r for r in creates if r["labels"]["template"] in edits_by_template]
    edited = rng.sample(editable, min(EDITS, len(editable)))
    for r in edited:
        e = edits_by_template[r["labels"]["template"]]
        chosen = {k: v for k, v in r["slots"].items() if k == "mention"}
        text = fill(e["text"], slots, rng, chosen)
        when = datetime.fromisoformat(r["ts"].replace("Z", "+00:00")) + timedelta(minutes=rng.randint(5, 60))
        ops.append({
            "op": "EDIT", "message_key": r["message_key"], "revision": 2,
            "ts": when.isoformat().replace("+00:00", "Z"), "channel": r["channel"], "author": r["author"],
            "text": text, "mentions": r["mentions"], "slots": chosen,
            "labels": labels(e, r["labels"]["need_to_know"], e["template"] + "-edit"),
        })
    edited_keys = {r["message_key"] for r in edited}
    deletable = [r for r in creates if r["message_key"] not in edited_keys]
    for r in rng.sample(deletable, DELETES):
        when = datetime.fromisoformat(r["ts"].replace("Z", "+00:00")) + timedelta(minutes=rng.randint(1, 30))
        ops.append({
            "op": "DELETE", "message_key": r["message_key"], "revision": 2,
            "ts": when.isoformat().replace("+00:00", "Z"), "channel": r["channel"], "author": r["author"],
            "text": None, "mentions": [], "slots": {}, "labels": None,
        })

    rows = sorted(creates + ops, key=lambda r: (r["ts"], r["message_key"], r["revision"]))
    out = ROOT / "corpus" / "corpus.jsonl"
    with out.open("w") as f:
        for seq, r in enumerate(rows, 1):
            r = {"seq": seq, **r}
            r.pop("slots")
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"wrote {len(rows)} rows to {out.relative_to(ROOT.parent.parent)}")


if __name__ == "__main__":
    main()
