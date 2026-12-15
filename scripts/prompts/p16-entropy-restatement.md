# P16 — Entropy restatement for the cooldown cadence (docs only; OWNER SIGN-OFF)

Repo: companion-2. Prerequisites: P9 (docs re-locked to the cooldown facts).
Fixes `docs/review-2025-12-15.md` H5. This prompt has a STOP POINT: the final
section it produces is flagged for owner sign-off and must not be presented as
accepted until the owner confirms.

## Problem (Grok red-team, 2025-12-15 audit)

`docs/digest-schema.md` section 7 argues the hint leaks "2.32 bits, no
accumulation" — computed for the ISO-week cadence. The shipped cadence is a
60–360 minute cooldown; a watcher of the main app's hint can accumulate MANY
samples per day, so "no accumulation" no longer holds as written. The
timing-channel residual (R15) was accepted by the owner for the old cadence.

## Task (docs + threat model only, no code)

1. Rewrite section 7's quantitative argument for the cooldown cadence:
   - State the observable: band (3 values incl. null/no-live-slot) + stop bit,
     per crossing, at most one crossing per cooldown window, window length
     owner-adjustable 60–360 min (default 360).
   - Compute the per-window information and the accumulation bound honestly
     (e.g. bits/day at 60 min vs 360 min vs the old weekly cadence).
   - State what limits accumulation: the approval tap (a human yes per
     crossing), the slot TTL/replace-never-append on the receiver, and the
     byte-identical re-transmission of the same struct.
2. Update `docs/threat-model.md` R15: keep it ACCEPTED only if the owner
   re-accepts at the new cadence. Write the residual as CONDITIONAL: "accepted
   at default 360 min pending owner re-confirmation; at 60 min the leakage
   rate is X bits/day — owner decision required". Mark the section
   `OWNER SIGN-OFF REQUIRED (P16)`.
3. Add one line to the P16 row in `scripts/prompts/README.md` when done:
   sign-off requested, not yet granted.

## Constraints

No code, no test changes. Be honest with the numbers — if accumulation is
significant at 60 min, say so plainly; the owner explicitly wants the choice,
not reassurance. Strict-model-safe language.
