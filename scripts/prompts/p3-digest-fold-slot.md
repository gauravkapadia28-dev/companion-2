# P3 — Digest fold, emit gating, and slot lifecycle

Repo: companion-2. Prerequisites: P1 (`DigestV2`), P2 (`LeakFilter`).

## Source of truth

`docs/digest-schema.md` sections 2 (sender fold), 3 (timing and retention),
6 assertions 11-15 and the fold-related parts of 6. One flagged owner decision:
the **stop-immediacy exception** (a stop emits ahead of the weekly gate) is
pending owner confirmation — implement it as a single named constant
(`immediateStopEmission = true`) so flipping it is a one-line change.

## Task

1. **Session outcome record** (module-side, not a port type): an internal
   outcome per session with `closenessStep: Int` in -2..+2, `stop: Boolean`,
   and the variant's outbound policy. Persist it in `ModuleStore` bound to the
   variant id, marked unsent.
2. **Fold** (pure function, unit-testable): given the unsent DIGEST-policy
   backlog — empty → no digest; any stop → `(2, UNCHANGED, YES)`; otherwise
   `(2, sign(sum(closenessStep)), NO)` with magnitude discarded. SEALED and
   NONE outcomes never reach the fold. Emission is unconditional on a non-empty
   DIGEST backlog, including all-neutral `(2, UNCHANGED, NO)`.
3. **Emit gate**: the port offers a digest only at/after local Monday 00:00 of
   an ISO week that has not already accepted one. Multi-week backlogs fold into
   ONE digest. Use the injected `Clock` (see `Gate.kt` for the existing
   pattern) — no `System.currentTimeMillis()` anywhere.
4. **Accept/reject lifecycle**: accept clears the backlog; reject keeps it and
   the sender retries the same canonical struct only. A reject is silent (no
   log, no tombstone). Empty return is a no-op.
5. **Slot** (receiver-side mirror, module simulates it in tests): at most one
   accepted digest retained — replace never append; a second accept in the same
   ISO week is rejected; the slot expires silently at the next local Monday
   00:00 after accept (hidden `slotExpiresAt`, not serialized, not readable
   from anything companion-visible).
6. **Emission path**: the digest string is produced by serializing the folded
   `DigestV2` to its canonical form and passing it through `LeakFilter`
   (P2). If LeakFilter rejects our own struct, that is a bug — fail the
   session, never emit a non-canonical byte.

## Tests

- Fold truth table: `+2,+2,-1` → WARMER+NO; `+2,-2` → UNCHANGED+NO; five `+2`
  and one `+1` → byte-identical WARMER+NO; any single stop → UNCHANGED+YES
  regardless of steps; neutral-only backlog → UNCHANGED+NO (still emitted).
- Policy isolation: SEALED/NONE-only backlogs emit nothing; extra SEALED
  sessions and a second variant id do not change the digest bytes.
- Clock: Tuesday session emits nothing Tuesday; at next Monday 00:00 exactly
  one digest; three elapsed weeks fold to one; backward clock jumps never emit.
- Slot: second same-week accept rejected, first slot unchanged; expiry clears
  silently, no tombstone; reject keeps backlog and retries identical bytes.

## Constraints

JVM only, `./gradlew :module:test` green. Follow `ModuleStore.kt` and
`Session.kt` style. No Android Keystore/backup work. Do not start the contract
suite (P4 owns it) — but name tests so P4 can extend the same files.
