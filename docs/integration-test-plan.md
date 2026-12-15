# Integration test plan — IntimacyBridge and the module boundary

Status: draft, synthesizing the Grok 4.7 and Kimi K2.7-code consultant reviews
(`scripts/consultant_out/r2/`). Nothing here is implemented yet.

## Premise

"One-way by construction" is not literally true inside one app process: the module's
code could open the main app's SQLite file, read its OpenRouter key, or import app
types, and port tests would stay green while that leak exists. So the boundary is
proven two ways: behavior on fakes, and a *dependency rule* enforced at build time.

All tests below run on the JVM with recording fakes and an injected clock — no
emulator, no live DeepSeek calls — so the whole suite stays on the push gate.

## Build-time boundary rule (the real containment test)

- An ArchUnit/Konsist rule fails the build if any module source imports the main
  app's database, keystore, OpenRouter client, or app-only types.
- The module's Gradle dependencies are audited: nothing app-side may appear.

## Behavior to prove (every push)

Snapshot hand-off:

1. The snapshot contains only persona, relationship state, chosen memories, and a
   capped transcript tail — never keys, file paths, or full history.
2. The port is read exactly once per session open; later mutations of app state are
   invisible to the session.
3. A closed or lapsed gate never calls the snapshot provider at all.

Prompt and policy:

4. Missing or empty `session_system.txt` results in no model call (fail-closed).
5. SEALED policy leaves the main app's store byte-for-byte unchanged.
6. A rejected digest writes nothing — including when the receiver throws mid-write.

Model client:

7. The model client is constructed only with the module key and the DeepSeek host.
8. Timeouts and 401s fail without logging snapshot content or keys (log-redaction
   asserted in the test).

Gate:

9. Clock is injected; tests set it forward and *backward* across both the day-apart
   rule and the 30-day lapse. Backward jumps must not unlock anything.

## Adversarial cases

- Digest smuggling: quotes, prompt fragments, keys, base64, homoglyphs, nested
  JSON, oversize payloads (feeds the LeakFilter corpus in `docs/leakfilter.md`).
- The digest handler re-entering the port (must be impossible by type, tested too).
- Prompt path traversal in PromptPack (`../` in the configured path).
- Store write errors under disk-full / exception injection: no partial state.

## Out of scope for the push gate

- Anything requiring an emulator or a live model call. Those become a separate,
  manually-run verification, not CI.

## Sequencing

Write this suite *before* implementing IntimacyBridge, and implement the bridge
against it (the consultants' shared recommendation): tests first, bridge second,
UI wiring last.
