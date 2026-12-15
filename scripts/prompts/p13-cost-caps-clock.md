# P13 — Cost caps that actually cap + clock correctness

Repo: companion-2. Prerequisites: P10 (ModelReply.costUsd now comes from
OpenRouter's usage.cost, possibly -1.0 unknown). Fixes
`docs/review-2025-12-15.md` H1 + H2.

## Problem (verified)

The per-session cap uses in-memory buffers (reset on process restart), a
double-counting check (`costSoFar + lastCost`, the total already includes the
last reply), runs after the user turn is recorded (a rejected turn pollutes
history), and the monthly cap is checked only in `enter()`. `monthKey()` calls
`clock()` instead of the passed `now`.

## Task

1. Persist spend in `ModuleStore` (kv, per variant — existing keys
   `spend.totalUsd` and the `yyyy-MM` month slice stay):
   - Session spend: new kv key `spend.session.<sessionId>` written after each
     turn; `turn()` reads it back (no in-memory buffer for enforcement;
     in-memory maps may be deleted).
   - Per-session cap check: refuse when the recorded session spend already
     meets/exceeds `perSessionCostCapUsd` BEFORE the call; OpenRouter reports
     cost post-call, so also compute a pre-call reservation estimate:
     `config.maxTokens / 1e6 * pinned price upper bound` is NOT available
     reliably — instead reserve `perSessionCostCapUsd` remainder check only
     (pre-call) and RECONCILE post-call: if `reply.costUsd` pushes the session
     over the cap, complete this turn (it already happened) but the NEXT turn
     refuses. Document that a single call can overshoot by at most one reply
     (bounded by `config.maxTokens`).
   - Unknown cost (-1.0 from P10): fail closed — treat the turn as cap-
     exceeding for enforcement purposes (record nothing, refuse the NEXT
     turn) and do NOT record the -1.0 into any spend total. Add a KDoc note.
   - Monthly cap: check in `turn()` as well as `enter()` (read the month
     slice, refuse when over `monthlyBudgetCapUsd`).
   - Move the user-turn `addTurn` AFTER the cap/policy checks so a refused
     turn writes nothing.
2. Clock correctness: `monthKey(now: Long)` takes the timestamp (UTC month,
   unchanged format); `enter()`/`turn()`/`recordSpend` pass their `now` down.
   The companion turn timestamp already uses `now` (P12).

## Tests

- Restart persistence: spend via the persistent store across two
  SessionManager instances (same store) — the cap still binds.
- Cap boundary: spend exactly at cap -> next turn refused; one reply over cap
  -> next turn refused; under -> allowed.
- Unknown cost: reply with costUsd -1.0 -> spend totals unchanged, next turn
  refused (fail-closed), nothing polluted.
- Rejected turn writes nothing: cap-exceeded turn leaves turns(), session
  spend, and month slice untouched.
- Month rollover with an injected clock: turn at 23:59:59 Dec 31 and
  00:00:01 Jan 1 land in different month slices; both enforce their own slice.
- Monthly cap enforced on the 2nd turn of a session (not only enter).

## Constraints

JVM only, `./gradlew :module:test` green. Do not change `ModelPolicy` fields,
`LeakFilter`, the digest path, or variant scoping (P15). Existing spend tests
must be updated to the persisted semantics, not deleted. Strict-model-safe
language.
