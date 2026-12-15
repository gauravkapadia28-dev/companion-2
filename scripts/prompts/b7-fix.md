# B7-fix — compile errors in PrivateRuntime.kt and PrivateScreens.kt

The Kotlin compiler rejected the two files below. Fix ONLY the errors listed; keep
everything else byte-for-byte identical in intent and style. Output the two COMPLETE
fixed files in the standard `--- FILE: path ---` shape. Do not redesign, do not add
features, do not reformat untouched lines.

## Verified true signatures (authoritative — the errors below came from guessing these wrong)

- `BridgeCompanionPort` lives in THIS SAME package `com.companionapp.privatechat`
  (not com.companionapp.core). Same-package classes need no import.
- `KeyVault` is `com.companionapp.KeyVault` (not core, not privatechat), constructor
  `KeyVault(context, alias: String = ..., prefix: String = "")`, methods `set(String?)`,
  `get(): String?`, `hasKey(): Boolean`.
- `com.companion2.module.AdultGate`: `confirmAdult(at: Long = clock())`, `unlock(at: Long = clock()): Boolean`,
  `isOpen(at: Long = clock()): Boolean`, `lock()` — every `at` HAS a default; a call
  that fails with "no value passed for parameter 'at'" is calling something else
  (check what the line actually calls and fix the call site).
- `com.companion2.module.ModelPolicy` has `val pinnedModel: String` and `ModelPolicy.DEFAULT`.
- `com.companion2.module.SessionManager.enter(now: Long = clock()): Long`,
  `suspend turn(sessionId: Long, userText: String, now: Long = clock()): String`,
  `exit(sessionId: Long, closenessStep: Int = 0, stop: Boolean = false, adultEmulated: Boolean = false, now: Long = clock())`.
- `PrivateGateStorage(dir, gateCodec)` implements `GateStorage` = `{ fun get(key: String): String?; fun put(key: String, value: String?) }`.
- `com.companionapp.core.IntimacyBridge(store: Store, clock: Clock, settings: () -> UserSettings, writeDigests: Boolean = false, memoryLines: Int = 40, transcriptLines: Int = 20, cooldownMinutes: Int = 360)`
  with `currentClosenessBand(): ClosenessBand?` and `currentAdultEmulation(): AdultEmulation?` (both nullable enums; `.name` gives the label string).
- `PrivateModuleStore(dir, storeCodec, codecFor)` is a `ModuleStore` with
  `turns(variantId, sessionId): List<Turn>`, `sessions(variantId)`, `createVariant(label, policy, at)`,
  `variants()`, `deleteVariant(variantId): Boolean`, `setVariantPolicy`, `setVariantCooldownMinutes`.

## Compiler errors (verbatim)

PrivateRuntime.kt:
- 11:30 Unresolved reference 'BridgeCompanionPort'.
- 13:30 Unresolved reference 'KeyVault'.
- 42:26 and 42:37 Unresolved reference 'KeyVault'.
- 58:44 Argument type mismatch: actual 'kotlin.text.MatchGroup?', expected 'kotlin.String?'; 58:63 No value passed for parameter 'name'.
- 84:57 Argument type mismatch: actual 'kotlin.String?', expected 'kotlin.Int'; no value passed for parameter 'value'.
- 86:50 Unresolved reference 'hasKey'.

PrivateScreens.kt:
- 178:37 Only safe (?.) or non-null asserted (!!!.) calls allowed on nullable receiver 'kotlin.String?'.
- 215:65 No value passed for parameter 'at'.
- 225:45 Only safe (?.) or non-null asserted (!!!.) calls allowed on nullable receiver 'kotlin.String?'.
- 264:19 Unresolved reference 'sessionId'.

(For the MatchGroup error at 58: the line is inside the manager() builder; find what
expression produces a MatchGroup and remove the stray regex/capture usage — there
should be no regex in this file at all. For 84: the vault call shape is wrong; the
correct calls are `set(key: String?)`, `get(): String?`, `hasKey(): Boolean`.)

## Rules

- Both files are attached in full below (in the --- FILE: blocks). Fix and output them complete.
- Fail closed everywhere; keep all privacy comments.
- No new files, no Gradle edits, no module edits.
