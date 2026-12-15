# B6 — PrivateStorage: encrypted file-backed ModuleStore + GateStorage (app side)

The module defines `interface ModuleStore` (all state: variants, sessions, turns,
outcomes, kv) and `interface GateStorage` (two kv methods), both currently only
implemented in-memory. On a real phone the module's private state must SURVIVE
process death and be DELETABLE BY SHREDDING: per-variant encrypted files in the
app's `noBackupFilesDir`, each encrypted under its own Android-Keystore key; deleting
a variant deletes its file AND destroys its key, so leftover bytes are unreadable.

Write exactly two files.

## File 1: app/src/main/java/com/companionapp/privatechat/PrivateStorage.kt

Package `com.companionapp.privatechat`. Pure Kotlin + java.io + kotlinx-serialization
ONLY — no Android imports in this file (Android glue lives in File 2).

```kotlin
interface VaultCodec {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(enc: ByteArray): ByteArray
    /** Destroys the underlying key. After this, existing ciphertext is unreadable forever. */
    fun destroy()
}

class PrivateModuleStore(
    private val dir: File,
    private val storeCodec: VaultCodec,       // protects variants.json + counters
    private val codecFor: (variantId: Long) -> VaultCodec,  // one codec (one key) per variant file
) : com.companion2.module.ModuleStore

class PrivateGateStorage(private val dir: File, private val gateCodec: VaultCodec) :
    com.companion2.module.GateStorage
```

- File layout inside `dir` (create it): `variants.json` (encrypted JSON: list of
  VariantRecord + nextId counters for variants/sessions/turns/outcomes),
  `variant-<id>.json` (encrypted JSON: that variant's sessions, turns, outcomes, kv map),
  `gate.json` (encrypted JSON kv map for the gate).
- The module's data classes (VariantRecord, SessionRecord, Turn, SessionOutcome) are
  NOT @Serializable and you must not modify the module: define private @Serializable
  DTO classes inside this file and map to/from the module types.
- Concurrency: @Synchronized on every mutating/reading method (match InMemoryModuleStore).
- `deleteVariant(variantId)`: delete `variant-<id>.json`, call `codecFor(variantId).destroy()`,
  remove from variants.json. Return false when the variant does not exist.
- Every load fails CLOSED: a missing file = empty state; a corrupt/undecryptable file =
  treat as empty (start fresh) and never throw out of a constructor or accessor.
- Keep comments short and in the repo's voice (plain, explains WHY for privacy choices).

## File 2: app/src/main/java/com/companionapp/privatechat/ModuleKeystore.kt

Thin Android glue, package `com.companionapp.privatechat`:

```kotlin
class AndroidVaultCodec(context: Context, alias: String) : VaultCodec
```

- AES/GCM/NoPadding with an AndroidKeyStore key under `alias` (generate on first use,
  like the app's existing KeyVault pattern), IV prepended to ciphertext.
- `destroy()`: `KeyStore.deleteEntry(alias)`.
- Also provide: `fun privateStoreDir(context: Context): File = context.noBackupFilesDir.resolve("companion2")`.
- Keep it minimal — under ~90 lines.

## File 3: app/src/test/java/com/companionapp/privatechat/PrivateStorageTest.kt

Pure JVM kotlin.test suite with a PassthroughCodec (no crypto, just tags bytes so
round-trips are observable) and a temp directory (@TempDir or manually created):

- createVariant + variants() round-trip; a NEW PrivateModuleStore over the SAME dir
  sees the variant (persistence across instances).
- sessions/turns/outcomes/kv round-trip per variant; two variants are isolated
  (variant A's turns are invisible to variant B).
- deleteVariant: file is gone from the dir, variant no longer listed, codec.destroy()
  was called (record it in the passthrough codec).
- GateStorage: put/get round-trip, null for missing key, persists across instances.
- Corrupt file (write garbage bytes over variants.json): a fresh store starts empty,
  does not throw.

## Rules

- Output only the three files, complete, in the standard `--- FILE: path ---` shape.
- Do not modify any module file. Do not touch Gradle files.
- Be compact: this is privacy plumbing, not prose. No license headers.
