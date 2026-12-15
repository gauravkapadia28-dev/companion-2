# P8 — Approver fail-closed + per-crossing approval rules

Repo: companion-2. Prerequisites: none (first prompt of the P8+ round; fixes the
live fail-open found in the 2025-12-15 audit, `docs/review-2025-12-15.md` C3).

## Source of truth

`docs/digest-schema.md` section 3 (cooldown emit gate) and owner decision 7
(P7 session): every crossing requires an explicit per-crossing approval tap;
stop outcomes bypass cooldown AND approval (explicit user stop only).

## Problem (verified in code)

`SessionManager.approver` is a public `var` defaulting to `{ true }`. Until the
module UI injects a real approval prompt, every cooldown-eligible digest
auto-approves: the locked spec is fail-open in enforced-safety code.

## Task

1. Change the default to fail-closed: `approver: (DigestV2) -> Boolean = { false }`.
2. Make the crossing rules explicit in `shouldEmitDigest` (and its docstring):
   - A stop outcome (`stop == true`, unsent) emits immediately WITHOUT cooldown
     and WITHOUT approval. This bypass is for explicit user stops ONLY — it is
     driven by the `stop` parameter the caller passes to `exit()`, never derived
     from gate state, errors, or timeouts.
   - Every other emission (INCLUDING the first-ever exit, which skips the
     cooldown but is still a crossing) requires `approver(digest) == true`.
     Approval refused -> backlog kept silently, retried at a later close
     (existing behavior, no log, no tombstone).
3. Update the KDoc on `approver` to state: the module UI MUST inject the real
   per-crossing approval prompt; the default exists so a misconfigured module
   fails closed (no digest crosses), not open.

## Tests

- Default construction: a cooldown-eligible DIGEST close emits nothing and
  leaves the backlog intact; a later close with an injected approver returning
  true emits the same canonical struct (byte-equal).
- First-ever exit with no `digest.lastAcceptedAt` recorded still requires
  approval (update the P7 test that assumed immediate emission).
- Stop bypass unaffected: stop emits with the default approver refusing.
- Refusal leaves no store trace (no log/counter/tombstone).

## Constraints

JVM only, `./gradlew :module:test` green — existing tests that relied on the
default-true approver must be UPDATED to inject an approver, not weakened.
Do not touch `LeakFilter`, `Contract.kt`, `Boundary.kt`, or the cooldown logic.
Strict-model-safe language.
