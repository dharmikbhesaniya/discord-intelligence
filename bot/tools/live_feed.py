#!/usr/bin/env python3
"""Post synthetic messages into a private Discord test server through channel webhooks.

Drives a live test of the bot without automating user accounts (self-bots break
Discord's terms). The bot processes webhook messages only if their ids are in
ATTENTION_INGEST_ALLOWEDWEBHOOKIDS. See bot/docs/live-testing.md.

    python3 bot/tools/live_feed.py scenes                 # the 6 demo scenes
    python3 bot/tools/live_feed.py corpus --limit 50      # first 50 corpus messages
    python3 bot/tools/live_feed.py scenes --dry-run       # print, send nothing

Config (default bot/tools/live-feed.local.json, git-ignored: webhook URLs are secrets):
    {"webhooks": {"incidents": "https://discord.com/api/webhooks/<id>/<token>", ...},
     "members":  {"p-designer": "<user id>", ...}}
Standard library only.
"""
import argparse
import json
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

BOT = Path(__file__).resolve().parents[1]

# Same scenes as bot/docs/demo-script.md and DemoScriptTests: (channel, shown as, text, mentioned personas)
SCENES = [
    ("incidents", "m-engineer-paused", "Production Redis is down, checkout API returning 500 errors for everyone", []),
    ("random", "p-backend", "lol this meme about kubernetes is too real", []),
    ("announcements", "p-backend", "Hackathon registration closes in 20 minutes! Sign up now", []),
    ("design", "p-pm", "@p-designer please review the onboarding mockups by Friday", ["p-designer"]),
    ("leads-private", "p-moderator", "We decided to delay the v2.4 launch by one week because of the payment bug", []),
    ("design", "p-pm", "Workshop on Kubernetes basics next week, sign up if you want a seat", []),
]


def corpus(limit):
    rows = []
    with (BOT / "contracts/corpus/corpus.jsonl").open() as f:
        for line in f:
            r = json.loads(line)
            if r["op"] == "CREATE":
                rows.append((r["channel"], r["author"], r["text"], r["mentions"]))
            if len(rows) == limit:
                break
    return rows


def with_mentions(text, mentioned, members):
    """Turn persona names into real Discord mentions; return text and the user ids allowed to be pinged."""
    ids = []
    for name in mentioned:
        uid = members.get(name)
        if uid is None:
            continue
        text = re.sub(r"@?\b" + re.escape(name) + r"\b", f"<@{uid}>", text)
        ids.append(uid)
    return text, ids


def post(url, body):
    req = urllib.request.Request(url + "?wait=true", data=json.dumps(body).encode(), method="POST",
                                 headers={"Content-Type": "application/json", "User-Agent": "attention-bot-live-feed"})
    while True:
        try:
            with urllib.request.urlopen(req, timeout=15) as res:
                return json.loads(res.read())["id"]
        except urllib.error.HTTPError as e:
            if e.code != 429:
                raise
            time.sleep(float(json.loads(e.read()).get("retry_after", 1)) + 0.1)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("source", choices=["scenes", "corpus"])
    p.add_argument("--limit", type=int, default=50, help="corpus messages to post")
    p.add_argument("--interval", type=float, default=3.0, help="seconds between messages")
    p.add_argument("--config", default=str(BOT / "tools/live-feed.local.json"))
    p.add_argument("--dry-run", action="store_true")
    a = p.parse_args()

    cfg = {"webhooks": {}, "members": {}} if a.dry_run and not Path(a.config).exists() else json.loads(Path(a.config).read_text())
    messages = SCENES if a.source == "scenes" else corpus(a.limit)
    skipped = 0
    for i, (channel, author, text, mentioned) in enumerate(messages, 1):
        url = cfg["webhooks"].get(channel)
        text, ids = with_mentions(text, mentioned, cfg["members"])
        if url is None and not a.dry_run:
            skipped += 1
            continue
        line = f"{i:4d} #{channel:<14} {author:<18} {text}"
        if a.dry_run:
            print(line)
            continue
        # Only the intended members can be pinged; @everyone / roles never.
        mid = post(url, {"content": text, "username": author, "allowed_mentions": {"parse": [], "users": ids}})
        print(f"{line}  -> {mid}", flush=True)
        time.sleep(a.interval)
    if skipped:
        print(f"skipped {skipped} messages for channels without a webhook in the config", file=sys.stderr)


if __name__ == "__main__":
    main()
