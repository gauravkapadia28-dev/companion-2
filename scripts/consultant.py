#!/usr/bin/env python3
"""
One-shot consultant: send a fixed briefing to a stronger model for an independent
architecture/plan review. Critique only — the consultant writes no code.

    python3 consultant.py --model moonshotai/kimi-k2.7-code --in briefing.md --out consultant_out

The briefing file is the whole user message. Keep prompts neutral: no pre-baked
questions, no steering toward a verdict.
"""

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

BASE = "https://openrouter.ai/api/v1/chat/completions"

SYSTEM = """You are a senior software consultant. You are given a description of a
personal software project: its intent, its architecture plan, and its current build
status. Assess it as you see fit. Do not write or rewrite code.

Structure your answer exactly as:
STRENGTHS: the strongest aspects, briefly
CONCERNS: the most significant risks, weaknesses or open questions
MISSING: anything important absent from the description or plan
NEXT: one recommendation on what to do next

Be specific and honest. If the information given is not enough to judge something,
say what you would need to see. Keep the whole answer under 600 words."""

DETAIL_SYSTEM = """You are a senior software consultant asked to SPECIFY, not to critique.
You are given the context of a personal software project and a detailing task: produce
the concrete specification the task asks for.

Rules:
- Output the spec itself: definitions, field lists, enums, ranges, rules, and the
  test assertions that would prove it. Markdown, exact, no filler.
- Where you make a design choice, state it and give one sentence of why.
- Where the context is genuinely insufficient, pick a conservative default, mark it
  ASSUMPTION, and move on.
- Do not write implementation code. Do not restate the project description."""


def fail(msg: str):
    print(msg, file=sys.stderr)
    sys.exit(1)


def call(model: str, key: str, user: str, max_tokens: int, system: str = SYSTEM,
         reasoning_tokens: int = None):
    body = {
        "model": model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": user},
        ],
        "max_tokens": max_tokens,
        "temperature": 0.2,
    }
    if reasoning_tokens:
        # Cap hidden reasoning and keep it out of the response; reasoning-style
        # models otherwise burn unbounded budget on invisible tokens.
        body["reasoning"] = {"max_tokens": reasoning_tokens, "exclude": True}
    req = urllib.request.Request(
        BASE,
        data=json.dumps(body).encode(),
        headers={
            "Authorization": f"Bearer {key}",
            "Content-Type": "application/json",
            "HTTP-Referer": "https://github.com/gauravkapadia28-dev/companion-2",
            "X-Title": "companion-2 consultant",
        },
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = json.loads(r.read().decode())
            text = data["choices"][0]["message"]["content"]
            usage = data.get("usage", {})
            print(f"  [{model}] in={usage.get('prompt_tokens', '?')} out={usage.get('completion_tokens', '?')} "
                  f"cost=${usage.get('cost', 0)}")
            if text is None:
                # Reasoning-style models can spend the whole budget on hidden reasoning
                # and return null content; retry once with double the room.
                if max_tokens < 16000:
                    print(f"  [{model}] null content at {max_tokens} tokens, retrying with {max_tokens * 2}")
                    return call(model, key, user, max_tokens * 2, system, reasoning_tokens)
                fail(f"[{model}] returned no content even at {max_tokens} tokens")
            return text, float(usage.get("cost", 0))
        except urllib.error.HTTPError as e:
            detail = e.read().decode()[:200]
            if e.code in (429, 500, 502, 503) and attempt < 2:
                wait = 20 * (attempt + 1)
                print(f"  [{model}] busy ({e.code}), waiting {wait}s")
                time.sleep(wait)
                continue
            fail(f"OpenRouter call failed: {e.code} {detail}")
        except urllib.error.URLError as e:
            if attempt < 2:
                time.sleep(10)
                continue
            fail(f"network error: {e}")
    fail("gave up after retries")


def main():
    ap = argparse.ArgumentParser(description="one-shot consultant review")
    ap.add_argument("--model", required=True)
    ap.add_argument("--in", dest="infile", required=True, help="path to the briefing file (sent as-is)")
    ap.add_argument("--out", default="consultant_out", help="output directory")
    ap.add_argument("--max-tokens", type=int, default=2000)
    ap.add_argument("--focus", default=None, help="one neutral sentence appended to the briefing")
    ap.add_argument("--mode", choices=["critique", "detail"], default="critique",
                    help="critique: STRENGTHS/CONCERNS review (default); detail: produce a specification")
    ap.add_argument("--reasoning-tokens", type=int, default=None,
                    help="cap hidden reasoning tokens for reasoning-style models (excluded from output)")
    args = ap.parse_args()

    key = os.environ.get("OPENROUTER_API_KEY")
    if not key:
        fail("set OPENROUTER_API_KEY first")
    # Windows consoles are often cp1252; never lose a paid answer to an encoding error.
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

    user = Path(args.infile).read_text(encoding="utf-8", errors="replace")
    if args.focus:
        user += f"\n\nFOCUS: {args.focus}\n"
    text, cost = call(args.model, key, user, args.max_tokens,
                      DETAIL_SYSTEM if args.mode == "detail" else SYSTEM,
                      args.reasoning_tokens)
    print("\n" + text + "\n")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    name = args.model.replace("/", "__")
    (out / f"{name}.md").write_text(text, encoding="utf-8")
    print(f"saved to {out / (name + '.md')}")
    print(f"COST:{cost}")


if __name__ == "__main__":
    main()
