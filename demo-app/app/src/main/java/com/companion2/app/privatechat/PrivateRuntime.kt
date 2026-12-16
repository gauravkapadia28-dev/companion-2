package com.companion2.app.privatechat

import android.content.Context
import com.companion2.module.Acceptance
import com.companion2.module.AdultGate
import com.companion2.module.CompanionIntake
import com.companion2.module.EntryStore
import com.companion2.module.IntakeMode
import com.companion2.module.ModelPolicy
import com.companion2.module.ModuleStore
import com.companion2.module.OpenRouterClient
import com.companion2.module.PromptPack
import com.companion2.module.SessionManager
import com.companion2.module.StoredSnapshotPort
import java.io.File

/**
 * Wires the private module into this app. Everything lives here: the 18+ gate, the
 * encrypted stores, the intake slot for the one shared snapshot, the variant sessions,
 * this app's own OpenRouter key, the system prompt and the pinned model with its spend
 * caps. Nothing here talks to companion-app; the snapshot arrives only through
 * ReceiveCompanionActivity, and nothing is ever sent back.
 */
class PrivateRuntime(private val context: Context) {

    private val managers = mutableMapOf<Long, SessionManager>()

    // One authoritative store per process lifetime: building a fresh instance per call
    // would give two in-memory indexes over the same files.
    @Volatile private var gateInstance: AdultGate? = null
    @Volatile private var storeInstance: ModuleStore? = null
    @Volatile private var entryStoreInstance: EntryStore? = null
    @Volatile private var intakeInstance: CompanionIntake? = null

    fun now(): Long = System.currentTimeMillis()

    /** The 18+ gate lives in its own namespace, separate from variant data. */
    fun gate(): AdultGate = gateInstance ?: synchronized(this) {
        gateInstance ?: AdultGate(
            PrivateGateStorage(privateStoreDir(context), AndroidVaultCodec(context, "companion2-gate")),
            { now() },
        ).also { gateInstance = it }
    }

    fun moduleStore(): ModuleStore = storeInstance ?: synchronized(this) {
        storeInstance ?: PrivateModuleStore(
            privateStoreDir(context),
            AndroidVaultCodec(context, "companion2-store"),
            { id -> AndroidVaultCodec(context, "companion2-variant-$id") },
        ).also { storeInstance = it }
    }

    fun entryStore(): EntryStore = entryStoreInstance ?: synchronized(this) {
        entryStoreInstance ?: PrivateEntryStore(
            privateStoreDir(context),
            AndroidVaultCodec(context, "companion2-entry"),
        ).also { entryStoreInstance = it }
    }

    fun intake(): CompanionIntake = intakeInstance ?: synchronized(this) {
        intakeInstance ?: CompanionIntake(entryStore(), { now() }).also { intakeInstance = it }
    }

    /** Entry point for the receive activity: one accept call, nothing else. */
    fun receive(mode: IntakeMode, rawPayload: String): Acceptance = intake().accept(mode, rawPayload, now())

    fun modelKeyVault(): KeyVault = KeyVault(context, alias = "companion2-openrouter", prefix = "module.")

    fun setModelKey(key: String?) = modelKeyVault().set(key)

    fun hasModelKey(): Boolean = modelKeyVault().hasKey()

    fun promptPack(): PromptPack = PromptPack { name -> promptText(name) }

    /**
     * Resolves a bundled prompt template by name: the files-dir override wins, then the
     * asset under companion2/, else null.
     */
    private fun promptText(name: String): String? {
        val f = File(privateStoreDir(context), name)
        if (f.isFile) return runCatching { f.readText() }.getOrNull()
        return runCatching {
            context.assets.open("companion2/$name").bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    /** The bundled default prompt (owner-editable in Settings); files-dir override wins. */
    fun systemPrompt(): String? = promptText(SYSTEM_PROMPT_FILE)

    fun saveSystemPrompt(text: String) {
        val f = systemPromptFile()
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    fun systemPromptFile(): File = File(privateStoreDir(context), SYSTEM_PROMPT_FILE)

    fun policy(): ModelPolicy = ModelPolicy.DEFAULT

    fun manager(variantId: Long): SessionManager = synchronized(managers) {
        managers.getOrPut(variantId) {
            SessionManager(
                port = StoredSnapshotPort(intake()),
                store = moduleStore(),
                gate = gate(),
                prompts = promptPack(),
                model = OpenRouterClient({ modelKeyVault().get() }),
                clock = { now() },
                policy = ModelPolicy.DEFAULT,
                variantId = variantId,
            )
        }
    }

    companion object {
        const val SYSTEM_PROMPT_FILE = "session_system.txt"
        const val MEMORY_SUMMARY_FILE = "memory_summary.txt"
    }
}