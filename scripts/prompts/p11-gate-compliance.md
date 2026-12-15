# P11 — Adult gate: single confirmation + lapse/stale-state correctness

Repo: companion-2. Prerequisites: P9 (docs describe the current gate).
Fixes `docs/review-2025-12-15.md` C2 (owner decision 3 breach, plus the
stale-confirmation re-open bug the crew review found).

## Source of truth

Owner decision 3: the unlock gate is a SINGLE adult confirmation; the 30-day
expiry is KEPT. Two-confirmation-a-day-apart is REMOVED. Confirmed in the
2025-12-15 audit: `AdultGate` still implements the removed ritual, and after a
lapse a stale `KEY_FIRST_CONFIRMED` lets `unlock()` re-open with no new
confirmation.

## Task

1. Rewrite `AdultGate` in `Gate.kt`:
   - `confirmAdult(at)` records the confirmation and, in the same call,
     unlocks (single confirmation). Keep a `confirmAdult`-then-`isOpen` flow.
   - Keep the 30-day window: open until `confirmAt + 30 days`, then lapsed.
   - Keep the lapse-persistence behavior from P4 (write `KEY_LAPSED_AT` on
     first observed lapse; backward clock jumps never un-lapse; `lock()`
     clears everything).
   - After a lapse, opening again REQUIRES a fresh `confirmAdult()`. No
     stored state may allow re-opening without one.
   - `unlock()` as a separate method is deleted if it is now redundant; if a
     public API depends on it, make it delegate to `confirmAdult` semantics
     and document that. Remove `DEFAULT_COOLDOWN_MS` (24h) entirely.
   - Migration: on construction (or first access), if
     `KEY_FIRST_CONFIRMED` exists from the old ritual, clear it (stale state
     must never count as a current confirmation).
   - Fix the docstring ("confirmed twice" -> single confirmation).
2. GateStorage stays as-is (interface + in-memory impl). Add a
   fake-persistent GateStorage test double (survives across instances within
   a test) so restart/lapse regressions are actually catchable — the in-memory
   impl resets every construction.

## Tests

- Single confirm opens immediately; second confirm unnecessary but harmless.
- 30-day lapse: at expiry `isOpen` false and lapsed persisted; backward clock
  jump does not re-open (existing GateLapseTest must still pass).
- After lapse: `isOpen` stays false until a NEW `confirmAdult`.
- Migration: pre-seed old-ritual keys (`gate.firstConfirmedAt` old timestamp)
  -> construction clears them; gate is locked until a fresh confirmation.
- Restart with the persistent double: open state survives; lapsed state
  survives and still requires a fresh confirmation.

## Constraints

JVM only, `./gradlew :module:test` green. Do not touch `Session.kt` (P12 owns
gate-in-session enforcement), `ModuleStore`, or the digest path. Existing
tests that encode the two-confirmation ritual must be REWRITTEN to the
single-confirmation law (the suite being green with the wrong ritual means
those tests encoded the bug — fix them, do not weaken them). Strict-model-safe
language.
