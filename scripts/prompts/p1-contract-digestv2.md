# P1 — Replace OutboundDigest with DigestV2 in Contract.kt

Repo: companion-2 (this repo). One file plus its test fallout; change nothing else.

## Task

In `module/src/main/kotlin/com/companion2/module/Contract.kt`:

1. Replace the `OutboundDigest` data class with:

```kotlin
/** The week-folded digest the module may hand the main app: tone sign and consent bit, nothing else.
 *  Acceptance on the wire is byte-equality against the four canonical strings in docs/digest-schema.md. */
@Serializable
data class DigestV2(
    val schemaVersion: Int,
    val closenessBand: ClosenessBand,
    val stopRequested: StopRequested,
)

@Serializable
enum class ClosenessBand { COLDER, UNCHANGED, WARMER }

@Serializable
enum class StopRequested { NO, YES }
```

2. Delete `OutboundDigest` entirely. No compatibility shim, no deprecated alias.
3. `SessionSnapshot`, `PersonaSnapshot`, `RelationshipState`, `MemoryLine`,
   `TranscriptLine`, and `contractJson` stay exactly as they are.
4. Update the file's KDoc where it describes the old digest shape.

## Fallout you must also fix

- Any module source or test referencing `OutboundDigest` (check
  `module/src/main/kotlin/com/companion2/module/` and `module/src/test/`).
  Update to `DigestV2` mechanically; do not redesign call sites — P2 and P3
  rebuild the send/receive logic.
- Do NOT implement LeakFilter, the fold, slot lifecycle, or any validation here.
  This prompt only changes the type. If a call site becomes obviously
  non-compiling in a way that forces design decisions, stub it minimally with a
  TODO naming prompt P2/P3.

## Definition of done

- `JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot" ./gradlew :module:test`
  passes on the JVM, no Android SDK needed.
- `grep -rn OutboundDigest module/` returns nothing.
- No file outside `module/` changed.
