#!/usr/bin/env python3
"""
A tiny crew on one OpenRouter key: a Planner, a Builder and a Reviewer, all cheap.

Run it on your own computer, with your key in an environment variable:

    export OPENROUTER_API_KEY=sk-or-...        (macOS/Linux)
    setx OPENROUTER_API_KEY "sk-or-..."        (Windows, once, then reopen the terminal)

    python3 crew.py run "build a simpler companion app: character cards, chat, memory"
    python3 crew.py plan "how should the memory table look?"
    python3 crew.py review "check this for bugs" --file module/src/main/kotlin/com/companion2/module/Session.kt

(On Windows use `python` instead of `python3`.)

Outputs land in crew_out/, newest round last. Cost of every call is printed as it happens.
Needs Python 3.9 or newer. Nothing but the standard library.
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

PLANNER = "deepseek/deepseek-v4.1-flash-1017"
BUILDER = "deepseek/deepseek-v4.1-flash-1017"
REVIEWER = "z-ai/glm-5.3-flash"
REVIEWER_FALLBACK = "deepseek/deepseek-v4.1-flash-1017"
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


def call(model: str, system: str, user: str, key: str, max_tokens: int, temperature: float):
    body = {
        "model": model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": user},
        ],
        "max_tokens": max_tokens,
        "temperature": temperature,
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
    last_detail = ""
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = json.loads(r.read().decode())
            message = data["choices"][0]["message"]
            text = message.get("content")
            if not text:
                fail(f"[{model}] returned no message content "
                     f"(finish reason: {data['choices'][0].get('finish_reason', '?')}); try again or raise --max-tokens")
            usage = data.get("usage", {})
            print(f"  [{model}] in={usage.get('prompt_tokens', '?')} out={usage.get('completion_tokens', '?')} "
                  f"cost=${usage.get('cost', 0)}")
            return text
        except urllib.error.HTTPError as e:
            last_detail = e.read().decode(errors="replace")[:200]
            if e.code in (408, 429, 500, 502, 503, 504) and attempt < 3:
                wait = 15 * (attempt + 1)
                print(f"  [{model}] busy ({e.code}), waiting {wait}s")
                time.sleep(wait)
                continue
        except urllib.error.URLError:
            last_detail = "network error"
            if attempt < 3:
                time.sleep(10)
                continue
        except (json.JSONDecodeError, KeyError, IndexError, TypeError) as e:
            last_detail = f"unparsable reply ({e.__class__.__name__})"
            if attempt < 3:
                time.sleep(5)
                continue
    fail(f"OpenRouter call failed after retries: {last_detail}")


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


def strip_fence(body: str) -> str:
    """Drop a markdown code fence the builder may have wrapped a file in."""
    lines = body.splitlines()
    if lines and lines[0].startswith("```"):
        lines = lines[1:]
    if lines and lines[-1].rstrip() == "```":
        lines = lines[:-1]
    return "\n".join(lines)


def parse_files(text: str):
    marks = list(FILE_RE.finditer(text))
    files = []
    for i, m in enumerate(marks):
        start = m.end()
        end = marks[i + 1].start() if i + 1 < len(marks) else len(text)
        body = strip_fence(text[start:end].strip())
        files.append((m.group(1).strip(), body))
    return files


def write_files(files: list, out_dir: Path):
    out_dir.mkdir(parents=True, exist_ok=True)
    root = out_dir.resolve()
    for name, body in files:
        target = (out_dir / name).resolve()
        if not (target == root or target.is_relative_to(root)):
            print(f"  skipped odd path {name}")
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(body, encoding="utf-8")
        print(f"  wrote {target}")


def first_line(text: str) -> str:
    stripped = text.strip()
    return stripped.splitlines()[0] if stripped else "(empty reply)"


def verdict(review: str) -> str:
    return "APPROVED" if first_line(review).upper().startswith("APPROVED") else "NEEDS_FIX"


def plan_text(task: str, files_text: str, key: str) -> str:
    user = f"TASK:\n{task}\n\nFILES:\n{files_text}" if files_text else f"TASK:\n{task}"
    return call(PLANNER, PLAN_SYSTEM, user, key, 2000, 0.3)


def build_files(task: str, plan: str, files_text: str, notes: str, out_dir: Path, round_no: int, max_tokens: int, key: str):
    user = f"TASK:\n{task}\n\nPLAN:\n{plan}\n\nREVIEW NOTES:\n{notes}\n\nFILES:\n{files_text}"
    built = call(BUILDER, BUILD_SYSTEM, user, key, max_tokens, 0.3)
    parsed = parse_files(built)
    if not parsed:
        fail("the builder returned no files; try rephrasing the task or raising --max-tokens")
    write_files(parsed, out_dir / f"round-{round_no}")
    return parsed


def review_files(task: str, built_text: str, key: str) -> str:
    user = f"TASK:\n{task}\n\nBUILT FILES:\n{built_text}"
    return call_reviewer(REVIEW_SYSTEM, user, key, 1000)


def cmd_plan(args, key):
    files_text = read_files(args.file)
    plan = plan_text(args.task, files_text, key)
    print("\n" + plan + "\n")
    out = Path(args.out or "crew_out")
    out.mkdir(parents=True, exist_ok=True)
    (out / "plan.md").write_text(plan, encoding="utf-8")
    print(f"saved to {out / 'plan.md'}")


def cmd_build(args, key):
    files_text = read_files(args.file)
    plan = args.plan or ""
    if plan and Path(plan).is_file():
        plan = Path(plan).read_text(encoding="utf-8")
    notes = Path(args.notes).read_text(encoding="utf-8") if args.notes else ""
    round_no = args.round or 1
    out_dir = Path(args.out or "crew_out")
    parsed = build_files(args.task, plan, files_text, notes, out_dir, round_no, args.max_tokens, key)
    print(f"files in {out_dir / f'round-{round_no}'}")
    return parsed


def cmd_review(args, key):
    built_text = read_files(args.file)
    if len(built_text) > MAX_REVIEW_CHARS:
        built_text = built_text[:MAX_REVIEW_CHARS] + "\n...(truncated)"
    review = review_files(args.task, built_text, key)
    print("\n" + review + "\n")
    out = Path(args.out or "crew_out")
    out.mkdir(parents=True, exist_ok=True)
    (out / f"review-round-{args.round or 1}.md").write_text(review, encoding="utf-8")
    return verdict(review)


def cmd_run(args, key):
    out = Path(args.out or "crew_out")
    out.mkdir(parents=True, exist_ok=True)

    files_text = read_files(args.file)
    print("== planner ==")
    plan = plan_text(args.task, files_text, key)
    (out / "plan.md").write_text(plan, encoding="utf-8")
    print(f"plan saved to {out / 'plan.md'}\n")

    notes = ""
    for rnd in range(1, args.max_rounds + 1):
        print(f"== builder (round {rnd}) ==")
        built_files = build_files(args.task, plan, files_text, notes, out, rnd, args.max_tokens, key)
        built_text = "\n\n".join(f"--- FILE: {n} ---\n{b}" for n, b in built_files)
        if len(built_text) > MAX_REVIEW_CHARS:
            built_text = built_text[:MAX_REVIEW_CHARS] + "\n...(truncated)"

        print(f"== reviewer (round {rnd}) ==")
        review = review_files(args.task, built_text, key)
        (out / f"review-round-{rnd}.md").write_text(review, encoding="utf-8")
        print(first_line(review) + f"  (full review: {out / f'review-round-{rnd}.md'})\n")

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

    add("plan", "just write a plan")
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
