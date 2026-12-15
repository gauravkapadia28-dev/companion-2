# B7 — PrivateRuntime + private mode screens

Compose the module into the running app and give it its screens. Two new files,
package `com.companionapp.privatechat`. The operator wires CompanionApp.kt, Root.kt
and SettingsScreen.kt themselves — do NOT output those.

## Available pieces (verified signatures)

Module (`com.companion2.module`, vendored as `:module`):
- `interface CompanionPort { fun snapshot(now: Long): SessionSnapshot?; fun applyDigest(digest: DigestV3): Boolean }`
- `class SessionManager(port, store: ModuleStore, gate: AdultGate, prompts: PromptPack, model: ModelClient, clock: () -> Long, policy: ModelPolicy = ModelPolicy.DEFAULT, config: ModuleConfig = ModuleConfig(), variantId: Long, var approver: (DigestV3) -> Boolean = { false })`
  - `enter(now): Long` opens a session; `suspend turn(sessionId, userText, now): String`; `exit(sessionId, closenessStep: Int = 0, stop: Boolean = false, adultEmulated: Boolean = false, now)`; `sessions(variantId)` via store; `spendStatus(...)`.
- `class AdultGate(store: GateStorage, clock: () -> Long)` with `confirmAdult(at)`, `unlock(at): Boolean`, `lock()`, `isOpen(at): Boolean`.
- `class OpenRouterClient(apiKey: () -> String?, baseUrl: String = ..., ...) : ModelClient`
- `class PromptPack(read: (String) -> String?)` — requires `read("session_system.txt")` to return the system prompt text or it errors. Templates use {{persona}} etc. but the module fills them.
- `enum class OutboundBoundary.Policy { SEALED, DIGEST }` (import as `OutboundBoundary.Policy`).
- `ModelPolicy.DEFAULT`.

App:
- `class CompanionApp : Application` with `store: SqliteStore` (implements the core `Store` the bridge wants), `clock: Clock` (has `now(): Long`), `scope: CoroutineScope`, `settings(): UserSettings`, `saveSettings(UserSettings)`.
- `class IntimacyBridge(store, clock: com.companionapp.core.Clock, settings: () -> UserSettings, writeDigests: Boolean = false, ...)` (com.companionapp.core) with `snapshotJson(now): String`, `applyDigestJson(json, now): Boolean`, `currentClosenessBand(): ClosenessBand?`, `currentAdultEmulation(): AdultEmulation?`, `enabled(): Boolean`.
- Ours from B5/B6: `class BridgeCompanionPort(bridge: IntimacyBridge) : CompanionPort`; `class PrivateModuleStore(dir: File, storeCodec: VaultCodec, codecFor: (Long) -> VaultCodec) : ModuleStore`; `class PrivateGateStorage(dir: File, gateCodec: VaultCodec) : GateStorage`; `class AndroidVaultCodec(context: Context, alias: String) : VaultCodec`; `fun privateStoreDir(context: Context): File`.
- `class KeyVault(context: Context, alias: String = ..., prefix: String = "")` with `set(String?)`, `get(): String?`, `hasKey(): Boolean`.

## File 1: privatechat/PrivateRuntime.kt

```kotlin
class PrivateRuntime(private val app: CompanionApp) {
    fun gate(): AdultGate                       // fresh PrivateGateStorage over privateStoreDir, alias "companion2-gate"
    fun moduleStore(): ModuleStore              // fresh PrivateModuleStore, store alias "companion2-store", per-variant "companion2-variant-<id>"
    fun modelKeyVault(): KeyVault               // alias "companion2-openrouter", prefix "module."
    fun bridge(): IntimacyBridge                // writeDigests = app.settings().intimacyModule
    fun manager(variantId: Long): SessionManager  // cached per variantId; port = BridgeCompanionPort(bridge()); model = OpenRouterClient({ modelKeyVault().get() }); prompts = promptPack()
    fun promptPack(): PromptPack                // read("session_system.txt") = filesDir/companion2/session_system.txt if present, else asset "companion2/session_system.txt", else null
    fun saveSystemPrompt(text: String)
    fun systemPrompt(): String?
    fun setModelKey(key: String?)               // delegates to the vault; null clears
    fun hasModelKey(): Boolean
}
```

- Per-crossing approval (owner decision 7): expose
  `val approvalRequest = MutableStateFlow<ApprovalRequest?>` where
  `class ApprovalRequest(val digest: DigestV3, val responder: CompletableDeferred<Boolean>)`.
  In `manager()`, set `approver = { digest -> requestApproval(digest) }`; requestApproval
  publishes the request and `runBlocking { responder.await() }` (the UI completes it;
  blocking the exit coroutine until the user taps is accepted for this personal app —
  comment that). Also expose `fun approve(request, allowed: Boolean)`.
- Clock everywhere: `{ app.clock.now() }`.
- Keep comments short and in the repo's voice.

## File 2: privatechat/PrivateScreens.kt

Material3 Compose, plain Column/Scroll screens matching the app's existing screen
style (no NavHost — the operator routes them from Root.kt). Three public composables
plus small private helpers:

- `@Composable fun PrivateGateScreen(runtime: PrivateRuntime, onUnlocked: () -> Unit)`:
  single adult confirmation (the module's own words: private area, one confirm).
  Button calls `runtime.gate().confirmAdult(...)` then `unlock(...)`; disabled state
  after; on unlocked call the callback. Plain and dignified, no shame copy.
- `@Composable fun PrivateVariantsScreen(runtime: PrivateRuntime, onBack: () -> Unit)`:
  - module model key entry first if `!hasModelKey()` (password field + save + status).
  - system prompt editor (OutlinedTextField multiline + save button) when missing.
  - variant list from `runtime.moduleStore().variants()`: label, policy chip
    (SEALED/DIGEST), cooldown minutes; tap a row -> `onOpenVariant(variantId)`.
  - create row: label field + policy FilterChips + create button (creates with
    `OutboundBoundary.Policy`, default cooldown via the store).
  - per-row delete with a confirm dialog that says the variant's key is destroyed
    ("shredded — nothing left to read").
- `@Composable fun PrivateChatScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit)`:
  - resume the latest open session or `enter()` a new one (inside LaunchedEffect/scope).
  - turns list from `runtime.moduleStore().turns(variantId, sessionId)` after each
    send; input row; send = `scope.launch { manager.turn(...) }` with a busy flag and
    error text (never crash on ModelException — show reason).
  - exit row: closenessStep chips (-1 / 0 / +1), an "something adults happened"
    checkbox, Exit button -> `manager.exit(sessionId, closenessStep, adultEmulated = checked)`
    then back to the variants screen. SEALED variants: same flow, no digest crosses.
  - approval dialog: collect `runtime.approvalRequest`; when non-null show a dialog:
    "The private module wants to send the main app a signal: <band> / <emulation>.
    Allow once?" Allow/Deny complete the deferred via `runtime.approve(...)`.
  - show the current outbound hints (`bridge().currentClosenessBand()` /
    `currentAdultEmulation()`) as one small line, e.g. "main app feels: WARMER, EMULATED"
    or "main app feels: nothing yet".
- No timestamps shown for private turns beyond what the module's Turn already has;
  do not display takenAt.

## Rules

- Output only the two files, complete. Compact code, short comments, no headers.
- Imports: androidx.compose.material3.*, foundation.layout.*, runtime.*, ui.unit.dp,
  kotlinx.coroutines.*, kotlinx.coroutines.flow.*. Match what you need; no experimental
  APIs beyond @OptIn(ExperimentalMaterial3Api::class) if truly needed.
- Fail closed and never crash: wrap module calls in runCatching and surface a short message.
