# P4 — JVM contract suite: build-time boundary rule + behavioral tests

Repo: companion-2. Prerequisites: P1-P3 done. This is the suite that must exist
BEFORE `IntimacyBridge` is implemented against it (owner sequencing decision).

## Source of truth

`docs/integration-test-plan.md` (the plan) and `docs/digest-schema.md` section 6
assertions 16-19 (re-ingestion + projection). Also `docs/threat-model.md`
section 5 lists which controls are TEST-enforced; cover the module-side ones.

## Task

1. **Build-time dependency rule.** Add Konsist or ArchUnit as a test-scoped
   dependency (pick whichever integrates more cleanly with the existing Gradle
   setup; Kotlin 2.1, JDK 17). One test fails the build if any module source
   imports: Android framework packages beyond what the module already uses,
   `java.io.File`-based storage access outside ModuleStore, or any
   `companionapp`/main-app package. Keep the rule list in one test file with
   one rule per concern, named after the doc that owns it
   (`contract.md`, `variant-isolation.md`).
2. **Re-ingestion tests** (the hole that must never reopen):
   - after an accepted digest, the bytes the module would hand the main app as
     a snapshot contain none of the digest field names or enum tokens, and the
     snapshot bytes equal the pre-apply bytes;
   - snapshot construction takes neither `DigestV2` nor the live hint as a
     parameter or component;
   - the fold/backlog is never readable through any snapshot-facing API.
3. **Projection tests**: the live hint exposes exactly `closenessBand` and
   `stopRequested`, exists only while the slot is unexpired, and
   `stopRequested=YES` turns the warmth bias off even if a stale double
   supplies WARMER. Memory-summarizer input never contains hint or digest bytes.
4. **State-unchanged assertions**: after accept — memories, transcript,
   relationship state, and snapshot inputs are byte-for-byte equal to pre-apply;
   no counter, no accept log, no timestamp column.
5. **Gate clock tests** (extend the existing Gate tests): forward AND backward
   jumps across the 30-day lapse; backward jumps never unlock; a closed or
   lapsed gate never reaches the snapshot provider.

## Constraints

- JVM only, no emulator, no live model calls, injected Clock everywhere.
  Whole suite stays on the push gate.
- Record what CANNOT be tested on the JVM (Keystore, backup exclusion, CE
  storage, FLAG_SECURE) as a SKIPPED-with-reason list in the test file header —
  those belong to the Android integration phase; do not fake them.
- Do not implement the bridge or any app-side code here.
