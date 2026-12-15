# P7 — Fast covert cadence: per-conversation cooldown + per-crossing approval

Repo: companion-2. Prerequisites: P3 (implemented: fold, gate, accept/reject
lifecycle, `immediateStopEmission`, top-level `foldDigest`, `markOutcomesSent`).

## Source of truth

`docs/digest-schema.md` section 3 (rewritten: cooldown emit gate, multi-window
fold, slot expiry = accept + cooldown) and the "Emit cadence" paragraph after
the section 3 table. Owner decision (P7 session), fixed:

- The ISO-week gate is REPLACED by a per-variant **cooldown gate**.
- Cooldown = per-variant setting, minutes, **clamped 60–360, default 360**.
- Every crossing requires an explicit **per-crossing approval**: nothing is
  handed to the port without the owner's yes for that specific digest.
- **Stop outcomes bypass both the cooldown and the approval** (safety over
  privacy; see section 2 of the doc).
- The wire format is UNCHANGED: the four canonical `DigestV2` vectors and
  `LeakFilter` stay exactly as they are. No timestamps, no new fields.

## Task

1. **Per-variant cadence setting**: stored in `ModuleStore` kv as
   `variant.<variantId>.digestCooldownMin` (P5 will migrate this into variant
   records; do not build the variant entity here). Read with clamp 60..360;
   missing/invalid value → 360. Write access via a small setter on
   `SessionManager` (e.g. `setDigestCooldownMinutes(variantId, minutes)`), so
   the module UI can wire it later.
2. **Approval gate**: `SessionManager` gains a constructor param
   `approver: (DigestV2) -> Boolean = { true }` — the module UI wires the
   per-crossing prompt; tests simulate it. Emission sequence at exit:
   fold -> canonical-string check via `LeakFilter.parse` (fail the session on
   null, as P3) -> `boundary.outbound` -> if a stop outcome exists among the
   unsent (immediate path): emit WITHOUT approval; else: if cooldown elapsed
   AND `approver(digest)` is true, emit; if approval is refused, keep the
   backlog silently and retry at a later close (no log, no tombstone).
3. **Cooldown gate**: emit eligible iff
   `now - lastAccepted >= cooldownMinutes * 60_000` (no lastAccepted recorded
   yet -> eligible). Every accept — including an immediate stop accept —
   records `digest.lastAcceptedAt` and starts a new cooldown window.
4. **Slot simulator update** (`DigestSlot` in test sources): second accept
   within one cooldown window is rejected with the slot unchanged; slot
   expiry = accept + cooldown (hidden, silent, no tombstone). Parameterize the
   simulator with the cooldown instead of the ISO-week logic.
5. **Remove the ISO-week gate logic** (`weekOf`, `DayOfWeek`/`LocalDate` usage
   in Session.kt) — replaced by elapsed-time comparison on the injected clock.
   Keep `KEY_LAST_ACCEPTED`, `markOutcomesSent`, `foldDigest`,
   `immediateStopEmission` as-is. Keep emission unconditional on a non-empty
   DIGEST backlog once the gate is open (all-neutral `(2, UNCHANGED, NO)` still
   emits).

## Tests (JVM, extend the existing files; P4 owns the full suite)

- Cadence: with cooldown 60 min and an outcome at T, a close at T+59m emits
  nothing; at T+60m (approver says yes) exactly one digest crosses; a second
  close inside the window emits nothing.
- Approval: approver returning false keeps the backlog and emits nothing;
  a later close with approver true emits the same canonical struct (byte-equal);
  refusal leaves no store trace.
- Setting: cooldown clamped — writing 0 or 5 yields 60; writing 9999 yields
  360; unset yields 360.
- Stop bypass: with the cooldown NOT elapsed and the approver always false, a
  stop outcome still emits immediately as `(2, UNCHANGED, YES)` and its accept
  starts a new cooldown window.
- Slot: second accept inside the window rejected, slot unchanged; accept +
  cooldown expiry clears silently; replace-never-append still holds across
  windows.
- Multi-window fold: outcomes from several elapsed windows (no accepts in
  between) fold into ONE digest.

## Constraints

JVM only, `./gradlew :module:test` green. Follow existing style. No Android
Keystore/backup work. Do not touch `LeakFilter`, `Contract.kt` wire types, or
`Boundary.kt`. Per-variant settings UI is out of scope (module UI phase); the
setter + kv storage are the whole surface. Strict-model-safe language.
