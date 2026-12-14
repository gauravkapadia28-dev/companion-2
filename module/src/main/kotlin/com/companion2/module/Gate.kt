package com.companion2.module

/**
 * The gate every session passes through. The module stays locked until the person using the phone
 * has confirmed twice that they are an adult and want it unlocked; no snapshot is read and no model
 * call is made while it is locked. The confirmation lives in the module's own store, not the app's.
 */
class AdultGate(private val store: ModuleStore, private val clock: () -> Long) {

    fun confirmAdult(at: Long = clock()) {
        store.put(KEY_FIRST_CONFIRMED, at.toString())
    }

    /**
     * The second confirmation, at least [cooldownMs] after the first, unlocks the module.
     * Returns false while the first confirmation is missing or too recent.
     */
    fun unlock(at: Long = clock(), cooldownMs: Long = DEFAULT_COOLDOWN_MS): Boolean {
        val first = store.get(KEY_FIRST_CONFIRMED)?.toLongOrNull() ?: return false
        if (at - first < cooldownMs) return false
        store.put(KEY_UNLOCKED_AT, at.toString())
        return true
    }

    fun lock() {
        store.put(KEY_UNLOCKED_AT, null)
        store.put(KEY_FIRST_CONFIRMED, null)
    }

    fun isOpen(at: Long = clock()): Boolean {
        val unlockedAt = store.get(KEY_UNLOCKED_AT)?.toLongOrNull() ?: return false
        return at - unlockedAt <= OPEN_FOR_MS
    }

    fun requireOpen(at: Long = clock() ) {
        check(isOpen(at)) { "the module is locked; confirm you are an adult and unlock it first" }
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 24L * 60 * 60 * 1000
        /** The unlock lapses after thirty days and asks for both confirmations again. */
        const val OPEN_FOR_MS = 30L * 24 * 60 * 60 * 1000
        const val KEY_FIRST_CONFIRMED = "gate.firstConfirmedAt"
        const val KEY_UNLOCKED_AT = "gate.unlockedAt"
    }
}
