# B5 — BridgeCompanionPort adapter (app side of the boundary)

Task for the crew builder. Write exactly two complete files.

## Context

The Android app (`:app`, package `com.companionapp`) depends on the vendored pure-Kotlin
module `:module` (package `com.companion2.module`). The ONLY door to the module is the
module's `CompanionPort` interface:

```kotlin
interface CompanionPort {
    fun snapshot(now: Long): SessionSnapshot?
    fun applyDigest(digest: DigestV3): Boolean
}
```

The app's own `IntimacyBridge` (com.companionapp.core.IntimacyBridge, full source
attached) provides `snapshotJson(now: Long): String` and
`applyDigestJson(json: String, now: Long): Boolean`.

## File 1: app/src/main/java/com/companionapp/privatechat/BridgeCompanionPort.kt

- Package `com.companionapp.privatechat`.
- `class BridgeCompanionPort(private val bridge: com.companionapp.core.IntimacyBridge) :
  com.companion2.module.CompanionPort`
- `snapshot(now)`: call `bridge.snapshotJson(now)`; empty string means "no character
  yet" -> return null (fail closed). Parse with `com.companion2.module.contractJson`
  into `SessionSnapshot`; any parse failure returns null, never throws.
- `applyDigest(digest)`: serialize with
  `contractJson.encodeToString(DigestV3.serializer(), digest)`, confirm the bytes are
  canonical via `LeakFilter.parse(serialized) != null`, then
  `bridge.applyDigestJson(serialized)`. On any failure return false. NEVER log or
  persist the payload.
- Keep the header comment short and in the repo's voice: this class is the whole
  app->module seam; the boundary is one-way by construction (app imports module,
  never the reverse).

## File 2: app/src/test/java/com/companionapp/privatechat/BridgeCompanionPortTest.kt

Pure JVM unit tests (kotlin.test + JUnit4 style, `kotlin.test.*` assertions), no
Android classes. Do NOT construct an IntimacyBridge (it needs the app's Store);
instead test the pure mapping logic directly:

- A realistic snapshot JSON (persona, relationship, memories, recentTranscript,
  takenAt) parses into a SessionSnapshot with the right fields (make the JSON by hand
  or by encoding a SessionSnapshot with contractJson and decoding it back).
- An empty string -> null. A garbage string -> null. A JSON missing takenAt -> null.
- The digest canonicalization: for each of the six legal DigestV3 values, the
  serialized string equals the exact canonical vector string (hardcode the six
  strings in the test, they are in LeakFilter's source). Assert equality and that
  LeakFilter.parse accepts them. Assert a tampered string (extra space, different
  field order, added field) fails the canonical check.
- To make the pure parts testable without a bridge, split the work into internal
  functions on the class or a small internal object in the same file, e.g.
  `parseSnapshotJson(json: String): SessionSnapshot?` and
  `canonicalDigestJson(digest: DigestV3): String?`, with the class methods calling
  them.

## Also needed (mention nothing, output only the two files)

The app's build.gradle.kts will get `testImplementation(kotlin("test"))` added by the
operator, so plain `kotlin.test` imports are fine. Do not add other files, do not
modify Gradle files, do not create a Store fake.
