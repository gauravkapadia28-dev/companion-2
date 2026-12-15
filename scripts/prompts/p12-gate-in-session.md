# P12 — Gate enforced on every model call + lapse-in-session semantics

Repo: companion-2. Prerequisites: P11 (single-confirmation gate).
Fixes `docs/review-2025-12-15.md` C4 (crew-review finding, verified: a session
open when the gate lapses or is locked keeps making model calls).

## Task

1. `SessionManager.turn()` must call `gate.requireOpen(now)` BEFORE anything
   else (before the session lookup, before the user turn is recorded, before
   any model call). A locked module makes no model calls, period.
2. Define lapse-in-session behavior (document it in the KDoc and the contract
   doc section this touches — coordinate with the wording P9 installed):
   - When the gate is closed at turn time: the call fails with the standard
     lock error; the user turn is NOT recorded (nothing is written); the
     session remains open in the store but unusable until the gate re-opens.
   - A session open across a lapse does NOT auto-close and does NOT emit
     anything: `exit()` on it still runs the normal outbound rules (fold ->
     cooldown -> approver), and the stop-bypass applies ONLY to an explicit
     user stop passed by the caller. A gate lapse or error must never produce
     a digest by itself.
3. While you are in `turn()` (do not expand scope beyond this): record the
   companion turn at the PASSED `now` instead of a second `clock()` call
   (`store.addTurn(..., at = now)`), and reject turns on sessions whose
   `endedAt` is already set (error, nothing written). (Full session-lifecycle
   cleanup is P15; these two lines are here because they are one-line
   correctness fixes in the same function.)

## Tests

- Lock mid-session: gate locked (or lapsed) -> `turn` throws the lock error;
  no user turn, no companion turn, no model call (assert via a counting fake
  client), no store mutation.
- Lapse-in-session exit: close the session after a lapse; with approver
  refusing, nothing emits; with an explicit user stop, the stop digest still
  emits (bypass intact, decision 7).
- Ended session: second `turn` on a closed session throws; store unchanged.
- Companion turn timestamp equals the passed `now`.

## Constraints

JVM only, `./gradlew :module:test` green. Do not touch `Gate.kt` (P11 owns it),
cost logic (P13), or `ModuleStore` scoping (P15). Strict-model-safe language.
