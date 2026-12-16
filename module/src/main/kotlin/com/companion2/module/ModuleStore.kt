package com.companion2.module

import java.util.concurrent.ConcurrentHashMap

data class VariantRecord(
    val variantId: Long,
    val label: String?,
    val createdAt: Long,
    val lastUsedAt: Long,
)

interface ModuleStore {
    // Variant CRUD
    fun createVariant(label: String?, at: Long): VariantRecord
    fun variants(): List<VariantRecord>
    fun variant(variantId: Long): VariantRecord?
    fun deleteVariant(variantId: Long): Boolean
    fun markVariantUsed(variantId: Long, at: Long)

    // Sessions
    fun openSession(variantId: Long, s: SessionRecord): Long
    fun closeSession(variantId: Long, id: Long, endedAt: Long)
    fun session(variantId: Long, id: Long): SessionRecord?
    fun sessions(variantId: Long): List<SessionRecord>

    /**
     * Delete a session and everything scoped to it (its turns and its session-scoped kv keys).
     * Variant-scoped, existence-guarded: returns false and writes nothing if the variant or
     * session does not exist. Outcomes are variant-scoped and are left untouched.
     */
    fun deleteSession(variantId: Long, sessionId: Long): Boolean

    // Turns
    fun addTurn(variantId: Long, t: Turn): Long
    fun turns(variantId: Long, sessionId: Long): List<Turn>

    /**
     * Edit a turn's text and timestamp. Variant-scoped, existence-guarded: returns null and
     * writes nothing if the variant or turn does not exist.
     */
    fun editTurn(variantId: Long, turnId: Long, text: String, at: Long): Turn?

    /**
     * Delete a turn. Variant-scoped, existence-guarded: returns false and writes nothing if
     * the variant or turn does not exist.
     */
    fun deleteTurn(variantId: Long, turnId: Long): Boolean

    // Outcomes
    fun addOutcome(variantId: Long, o: SessionOutcome): Long
    fun getOutcomes(variantId: Long): List<SessionOutcome>

    // KV
    fun get(variantId: Long, key: String): String?
    fun put(variantId: Long, key: String, value: String?)
}

data class SessionRecord(
    val id: Long = 0,
    val variantId: Long,
    val startedAt: Long,
    val endedAt: Long? = null,
    val snapshotJson: String,
)

data class Turn(
    val id: Long = 0,
    val variantId: Long,
    val sessionId: Long,
    val role: String,
    val text: String,
    val at: Long,
)

data class SessionOutcome(
    val id: Long = 0,
    val variantId: Long,
    /** Colder/Same/Warmer rating as a step (-1/0/+1); internal to this app. */
    val closenessStep: Int,
    /** Internal stop marker; never leaves this app. */
    val stop: Boolean,
    /**
     * Latched only when adult interactions were actually emulated during the
     * session — never on a request, mode selection, or textual assertion.
     * Internal to this app; nothing folds or sends it anywhere.
     */
    val adultEmulated: Boolean = false,
    val createdAt: Long
)

class InMemoryModuleStore : ModuleStore {
    /** Gate confirmations live outside every variant namespace (see [GateStorage]). */
    val gateStorage = InMemoryGateStorage()

    private val variants = ConcurrentHashMap<Long, VariantRecord>()
    private val sessions = ConcurrentHashMap<Long, MutableList<SessionRecord>>()
    private val turns = ConcurrentHashMap<Long, MutableList<Turn>>()
    private val outcomes = ConcurrentHashMap<Long, MutableList<SessionOutcome>>()
    private val kv = ConcurrentHashMap<Pair<Long, String>, String>()
    private var nextVariantId = 1L
    private var nextSessionId = 1L
    private var nextTurnId = 1L
    private var nextOutcomeId = 1L
    var onVariantContentKeyDestroyed: ((Long) -> Unit)? = null

    @Synchronized override fun createVariant(label: String?, at: Long): VariantRecord {
        val id = nextVariantId++
        val record = VariantRecord(id, label, at, at)
        variants[id] = record
        return record
    }

    @Synchronized override fun variants() = variants.values.toList()
    @Synchronized override fun variant(variantId: Long) = variants[variantId]

    @Synchronized override fun deleteVariant(variantId: Long): Boolean {
        if (!variants.containsKey(variantId)) return false
        variants.remove(variantId)
        sessions.remove(variantId)
        turns.remove(variantId)
        outcomes.remove(variantId)
        kv.keys.removeAll { it.first == variantId }
        onVariantContentKeyDestroyed?.invoke(variantId)
        return true
    }

    @Synchronized override fun markVariantUsed(variantId: Long, at: Long) {
        variants[variantId]?.let {
            variants[variantId] = it.copy(lastUsedAt = at)
        }
    }

    @Synchronized override fun openSession(variantId: Long, s: SessionRecord): Long {
        require(variants.containsKey(variantId)) { "Variant $variantId does not exist" }
        require(s.variantId == variantId) { "Session variantId mismatch" }
        val id = nextSessionId++
        sessions.computeIfAbsent(variantId) { mutableListOf() }.add(s.copy(id = id))
        return id
    }

    @Synchronized override fun closeSession(variantId: Long, id: Long, endedAt: Long) {
        sessions[variantId]?.find { it.id == id }?.let {
            sessions[variantId]!![sessions[variantId]!!.indexOf(it)] = it.copy(endedAt = endedAt)
        }
    }

    @Synchronized override fun session(variantId: Long, id: Long) = sessions[variantId]?.find { it.id == id }
    @Synchronized override fun sessions(variantId: Long) = sessions[variantId]?.toList() ?: emptyList()

    @Synchronized override fun deleteSession(variantId: Long, sessionId: Long): Boolean {
        if (!variants.containsKey(variantId)) return false
        val sessionList = sessions[variantId] ?: return false
        if (!sessionList.removeAll { it.id == sessionId }) return false
        turns[variantId]?.removeAll { it.sessionId == sessionId }
        kv.remove(variantId to SessionManager.sessionSpendKey(sessionId))
        kv.remove(variantId to SessionManager.sessionUnknownKey(sessionId))
        return true
    }

    @Synchronized override fun addTurn(variantId: Long, t: Turn): Long {
        require(variants.containsKey(variantId)) { "Variant $variantId does not exist" }
        require(t.variantId == variantId) { "Turn variantId mismatch" }
        val id = nextTurnId++
        turns.computeIfAbsent(variantId) { mutableListOf() }.add(t.copy(id = id))
        return id
    }

    @Synchronized override fun turns(variantId: Long, sessionId: Long) = 
        turns[variantId]?.filter { it.sessionId == sessionId } ?: emptyList()

    @Synchronized override fun editTurn(variantId: Long, turnId: Long, text: String, at: Long): Turn? {
        if (!variants.containsKey(variantId)) return null
        val list = turns[variantId] ?: return null
        val idx = list.indexOfFirst { it.id == turnId }
        if (idx < 0) return null
        val updated = list[idx].copy(text = text, at = at)
        list[idx] = updated
        return updated
    }

    @Synchronized override fun deleteTurn(variantId: Long, turnId: Long): Boolean {
        if (!variants.containsKey(variantId)) return false
        val list = turns[variantId] ?: return false
        return list.removeAll { it.id == turnId }
    }

    @Synchronized override fun addOutcome(variantId: Long, o: SessionOutcome): Long {
        require(variants.containsKey(variantId)) { "Variant $variantId does not exist" }
        require(o.variantId == variantId) { "Outcome variantId mismatch" }
        val id = nextOutcomeId++
        outcomes.computeIfAbsent(variantId) { mutableListOf() }.add(o.copy(id = id))
        return id
    }

    @Synchronized override fun getOutcomes(variantId: Long) = outcomes[variantId]?.toList() ?: emptyList()

    @Synchronized override fun get(variantId: Long, key: String) = kv[variantId to key]
    @Synchronized override fun put(variantId: Long, key: String, value: String?) {
        if (value == null) kv.remove(variantId to key) else kv[variantId to key] = value
    }
}