# B2 — Main-app: hint must never become text (contract test)

Repo: MAIN APP (gauravkapadia28-dev/companion-app), not companion-2.
Prerequisites: B1 (done — IntimacyBridge landed). Fixes the top residual from
the 2025-12-15 audit (GPT-5.2 + Grok + V4.1-Flash all flagged it): the digest
hint can be paraphrased by the main companion into transcript/memory text,
which then re-enters the module through the next snapshot's
`recentTranscript`/chosen memories. Snapshot-bytes-unchanged tests do NOT
catch this path.

## Why this is JVM work, not Android work

The re-ingestion hole is testable in the main app's existing JVM suite; it
does not need Keystore, CE storage, or any device. Deferring it to the
Android integration phase leaves the highest-rated residual untested.

## Task

1. Add a contract test (same JVM suite as `IntimacyBridgeTest`) asserting the
   hint CANNOT reach model-visible or persisted text:
   - The hint accessors (`currentClosenessBand()` / `currentStopRequested()`)
     return typed enums only; assert no String overload or serialized form of
     the slot exists on the bridge/store surface that the prompt builder or
     memory writer could consume.
   - Render the companion's system prompt the way the app builds it (or call
     the prompt-building function) while a hint is live, and assert the
     rendered prompt contains none of the enum names/canonical tokens
     (WARMER, COLDER, UNCHANGED, stop-requested forms) and no digest field
     names (closenessBand, stopRequested, schemaVersion).
   - Persist a turn + a memory while a hint is live; re-read the Store and
     assert no enum token appears in any transcript row, memory row, or
     snapshot-producing query result.
2. If the app's prompt builder legitimately needs to KNOW the band to emulate
   realism (owner's stated intent: the digest feeds realism emulation), the
   boundary is: the builder may branch on the enum, but the enum's NAME or any
   digest vocabulary must never be stringified into model-visible text. Test
   exactly that distinction: allow branching, forbid interpolation. If the
   current implementation interpolates, FIX the implementation, not the test.
3. While in the repo (small, related): note in the PR/commit message that
   `UpdateServerTest` fails on machines without `python3` on PATH
   (pre-existing, unrelated) and that two intermediate commits on remote main
   (placeholder mistake + restore) can be squashed locally.

## Constraints

Main-app repo, main branch, its own test command. Do not change the wire
format or `IntimacyBridge` semantics from B1. Neutral language: this test
must be readable by a content-restricted model without exposing what the
module contains (mirror B1's discipline).
