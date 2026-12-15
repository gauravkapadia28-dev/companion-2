# P15 — Variant-scoping + session-lifecycle hygiene

Repo: companion-2. Prerequisites: P12 and P13 (turn() already touched by both;
this is the last edit to it). Fixes `docs/review-2025-12-15.md` H6 + H7.

## Task

1. `setDigestCooldownMinutes` currently accepts an arbitrary `variantId` on a
   manager bound to one variant (cross-variant mutation). Make the binding
   uniform: drop the parameter and operate on the manager's own `variantId`;
   if any caller needs cross-variant setting, that belongs on `ModuleStore`
   (which already has `setVariantCooldownMinutes`) — do not add a second
   path. Update call sites/tests.
2. `ModuleStore.createVariant` (or wherever the default is set): use the
   `DEFAULT_COOLDOWN_MIN` constant instead of a hardcoded `360` so the two
   cannot drift.
3. Session lifecycle (completing what P12 started): on `SessionManager.exit`
   of an already-closed session, throw the same "no session" style error
   rather than double-closing (closeSession on an ended session must not
   overwrite `endedAt` or re-append outcomes). Turn-level rejection is
   already in P12; this is the exit-side guard.

## Tests

- A manager bound to variant A cannot change variant B's cooldown (compile-
  level: no variantId param; behavior-level: B's setting unchanged).
- createVariant default equals DEFAULT_COOLDOWN_MIN (assert the constant
  relationship, not the literal).
- Double exit throws; store state after the first exit is untouched by the
  second attempt (endedAt, outcomes, backlog).

## Constraints

JVM only, `./gradlew :module:test` green. No other scoping changes; do not
rename public store APIs. Strict-model-safe language.
