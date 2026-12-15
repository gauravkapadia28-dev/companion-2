#!/usr/bin/env python3
"""
A tiny crew on one OpenRouter key: a Planner, a Builder and a Reviewer, all cheap.

Run it on your own computer, with your key in an environment variable:

    export OPENROUTER_API_KEY=sk-or-...        (macOS/Linux)
    setx OPENROUTER_API_KEY "sk-or-..."        (Windows, once, then reopen the terminal)

    python3 crew.py run "build a simpler companion app: character cards, chat, memory"
    python3 crew.py plan "how should the memory table look?"
    python3 crew.py review --file module/src/main/kotlin/com/companion2/module/Session.kt

Outputs land in crew_out/, newest round last. Cost of every call is printed as it happens.
"""

import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

PLANNER = "deepseek/deepseek-v4.1-flash-1214"
BUILDER = "deepseek/deepseek-v4.1-flash-1214"
REVIEWER = "deepseek/deepseek-chat"
REVIEWER_FALLBACK = "deepseek/deepseek-v4.1-flash-1214"
MAX_REVIEW_CHARS = 60_000

BASE = "https://openrouter.ai/api/v1/chat/completions"

PLAN_SYSTEM = """You are a software planner. From the task and any files given, write a short plan:
what to build, the file list with one line per file, and the order of work. No code in the plan.
Keep it under 60 lines. Assume plain Kotlin or Python unless the task says otherwise."""

BUILD_SYSTEM = """You are a careful builder. You get a task, a plan, optional files and the last
review notes. Write the complete files that the plan calls for. Rules:
- Output every file in exactly this shape, with no text before or between files:

--- FILE: relative/path/to/file.kt ---
<full file content>

- Files must be complete and runnable, not fragments. Match the style of any files given.
- Address the review notes if there are any."""

REVIEW_SYSTEM = """You are a strict but fair reviewer. You get a task and the built files.
Check: does it answer the task, does it look runnable, are there bugs, missing pieces or style drift?
Answer with exactly one of:
APPROVED
NEEDS_FIX
followed by at most ten short bullet points of what to fix. No other text."""


def fail(msg: str):
    print(msg, file=sys.stderr)
    sys.exit(1)


def call(model: str, system: str, user: str, key: str, max_tokens: int, temperature: float, _retry_depth: int = 0):
    body = {
        "model": model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": user},
        ],
        "max_tokens": max_tokens,
        "temperature": temperature,
        # Cap hidden reasoning and keep it out of the response; reasoning-style
        # models otherwise burn the whole budget and return null content.
        "reasoning": {"max_tokens": 3000, "exclude": True},
    }
    req = urllib.request.Request(
        BASE,
        data=json.dumps(body).encode(),
        headers={
            "Authorization": f"Bearer {key}",
            "Content-Type": "application/json",
            "HTTP-Referer": "https://github.com/gauravkapadia28-dev/companion-2",
            "X-Title": "companion-2 crew",
        },
    )
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = json.loads(r.read().decode())
            text = data["choices"][0]["message"]["content"]
            usage = data.get("usage", {})
            print(f"  [{model}] in={usage.get('prompt_tokens', '?')} out={usage.get('completion_tokens', '?')} "
                  f"cost=${usage.get('cost', 0)}")
            if text is None:
                # Reasoning-style models can spend the whole budget on hidden reasoning
                # and return null content. Each null retry is PAID for, so escalate
                # the cap up the ladder 2x then 4x and then give up (the reviewer
                # path has a cheap fallback model; the builder path reports the loss).
                if _retry_depth < 2:
                    bumped = max_tokens * 2
                    print(f"  [{model}] null content at {max_tokens} tokens, retrying with {bumped}")
                    return call(model, system, user, key, bumped, temperature, _retry_depth=_retry_depth + 1)
                fail(f"[{model}] returned no content even at {max_tokens} tokens")
            return text
        except urllib.error.HTTPError as e:
            detail = e.read().decode()[:200]
            if e.code in (429, 500, 502, 503) and attempt < 3:
                wait = 15 * (attempt + 1)
                print(f"  [{model}] busy ({e.code}), waiting {wait}s")
                time.sleep(wait)
                continue
            fail(f"OpenRouter call failed: {e.code} {detail}")
        except urllib.error.URLError as e:
            if attempt < 3:
                time.sleep(10)
                continue
            fail(f"network error: {e}")
    fail("gave up after retries")


def call_reviewer(system: str, user: str, key: str, max_tokens: int) -> str:
    try:
        return call(REVIEWER, system, user, key, max_tokens, 0.2)
    except SystemExit:
        print(f"  reviewer {REVIEWER} unavailable, falling back to {REVIEWER_FALLBACK}")
        return call(REVIEWER_FALLBACK, system, user, key, max_tokens, 0.2)


def read_files(paths):
    parts = []
    for p in paths:
        f = Path(p)
        if not f.is_file():
            fail(f"no such file: {p}")
        parts.append(f"--- FILE: {f} ---\n{f.read_text(encoding='utf-8', errors='replace')}")
    return "\n\n".join(parts)


FILE_RE = re.compile(r"^--- FILE: (.+?) ---\s*$", re.MULTILINE)


def parse_files(text: str):
    marks = list(FILE_RE.finditer(text))
    files = []
    for i, m in enumerate(marks):
        start = m.end()
        end = marks[i + 1].start() if i + 1 < len(marks) else len(text)
        body = text[start:end].strip().strip("`")
        files.append((m.group(1).strip(), body))
    return files


def write_files(files: list, out_dir: Path):
    out_dir.mkdir(parents=True, exist_ok=True)
    for name, body in files:
        target = out_dir / name
        if not str(target.resolve()).startswith(str(out_dir.resolve())):
            # Keep the file instead of dropping it: flatten the path so nothing paid for is lost.
            flat = re.sub(r"[^\w.-]+", "__", name)
            target = out_dir / flat
            print(f"  path outside {out_dir}, saved flattened as {flat}")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(body, encoding="utf-8")
        print(f"  wrote {target}")


def verdict(review: str):
    head = review.strip().splitlines()[0].strip().upper() if review.strip() else ""
    return "APPROVED" if head.startswith("APPROVED") else "NEEDS_FIX"


def cmd_plan(args, key):
    files = read_files(args.file)
    user = f"TASK:\n{args.task}\n\nFILES:\n{files}" if files else f"TASK:\n{args.task}"
    plan = call(PLANNER, PLAN_SYSTEM, user, key, 2000, 0.3)
    print("\n" + plan + "\n")
    out = Path(args.out or "crew_out")
    (out / "plan.md").write_text(plan, encoding="utf-8")
    print(f"saved to {out / 'plan.md'}")


def cmd_build(args, key):
    files = read_files(args.file)
    notes = Path(args.notes).read_text(encoding="utf-8") if args.notes else ""
    plan = args.plan or ""
    if plan and Path(plan).is_file():
        plan = Path(plan).read_text(encoding="utf-8")
    round_no = args.round or 1
    user = f"TASK:\n{args.task}\n\nPLAN:\n{plan}\n\nREVIEW NOTES:\n{notes}\n\nFILES:\n{files}"
    built = call(BUILDER, BUILD_SYSTEM, user, key, args.max_tokens, 0.3)
    parsed = parse_files(built)
    if not parsed:
        fail("the builder returned no files; try rephrasing the task or raising --max-tokens")
    write_files(parsed, Path(args.out or "crew_out") / f"round-{round_no}")
    return parsed


def cmd_review(args, key):
    files = read_files(args.file)
    if len(files) > MAX_REVIEW_CHARS:
        files = files[:MAX_REVIEW_CHARS] + "\n...(truncated)"
    user = f"TASK:\n{args.task}\n\nBUILT FILES:\n{files}"
    review = call_reviewer(REVIEW_SYSTEM, user, key, 3000)
    print("\n" + review + "\n")
    out = Path(args.out or "crew_out")
    out.mkdir(parents=True, exist_ok=True)
    (out / f"review-round-{args.round or 1}.md").write_text(review, encoding="utf-8")
    return verdict(review)


def cmd_run(args, key):
    out = Path(args.out or "crew_out")
    out.mkdir(parents=True, exist_ok=True)

    files = read_files(args.file)
    user = f"TASK:\n{args.task}\n\nFILES:\n{files}" if files else f"TASK:\n{args.task}"
    print("== planner ==")
    plan = call(PLANNER, PLAN_SYSTEM, user, key, 2000, 0.3)
    (out / "plan.md").write_text(plan, encoding="utf-8")
    print(f"plan saved to {out / 'plan.md'}\n")

    notes = ""
    for rnd in range(1, args.max_rounds + 1):
        print(f"== builder (round {rnd}) ==")
        built_files = cmd_build(argparse.Namespace(
            task=args.task, plan=plan, file=args.file, notes=None, round=rnd,
            out=str(out), max_tokens=args.max_tokens,
        ), key)
        built_text = "\n\n".join(f"--- FILE: {n} ---\n{b}" for n, b in built_files)
        if len(built_text) > MAX_REVIEW_CHARS:
            built_text = built_text[:MAX_REVIEW_CHARS] + "\n...(truncated)"

        print(f"== reviewer (round {rnd}) ==")
        review_user = f"TASK:\n{args.task}\n\nBUILT FILES:\n{built_text}"
        review = call_reviewer(REVIEW_SYSTEM, review_user, key, 3000)
        (out / f"review-round-{rnd}.md").write_text(review, encoding="utf-8")
        print(review.strip().splitlines()[0] + f"  (full review: {out / f'review-round-{rnd}.md'})\n")

        if verdict(review) == "APPROVED":
            print(f"approved after {rnd} round(s). Files in {out / f'round-{rnd}'}")
            return
        notes = review

    print(f"stopped after {args.max_rounds} rounds without approval; last files in {out / f'round-{args.max_rounds}'}")


def main():
    ap = argparse.ArgumentParser(description="plan, build and review with cheap OpenRouter models")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def add(name, help_text, needs_task=True):
        p = sub.add_parser(name, help=help_text)
        if needs_task:
            p.add_argument("task", help="the job, in plain English")
        p.add_argument("--file", action="append", default=[], help="a file to include (repeatable)")
        p.add_argument("--out", help="output directory (default crew_out)")
        return p

    plan_p = add("plan", "just write a plan")
    build_p = add("build", "write the files for a task")
    build_p.add_argument("--plan", help="plan text or a path to plan.md")
    build_p.add_argument("--notes", help="path to review notes to address")
    build_p.add_argument("--round", type=int, default=1)
    build_p.add_argument("--max-tokens", type=int, default=8000)
    review_p = add("review", "review built files")
    review_p.add_argument("--round", type=int, default=1)
    run_p = add("run", "plan, then build+review in a loop")
    run_p.add_argument("--max-rounds", type=int, default=4)
    run_p.add_argument("--max-tokens", type=int, default=8000)

    args = ap.parse_args()
    key = os.environ.get("OPENROUTER_API_KEY")
    if not key:
        fail("set OPENROUTER_API_KEY first (see the docstring at the top of this file)")

    {"plan": cmd_plan, "build": cmd_build, "review": cmd_review, "run": cmd_run}[args.cmd](args, key)


if __name__ == "__main__":
    main()
