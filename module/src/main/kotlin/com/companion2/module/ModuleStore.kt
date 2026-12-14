package com.companion2.module

/**
 * Persistence the module owns outright. Session turns and their content live only here, never in
 * the companion app's stores; the app's SQLite never sees this class. The app implements it over
 * its own private storage; tests use [InMemoryModuleStore].
 */
interface ModuleStore {
    fun openSession(s: SessionRecord): Long
    fun closeSession(id: Long, endedAt: Long)
    fun session(id: Long): SessionRecord?
    fun sessions(): List<SessionRecord>

    fun addTurn(t: Turn): Long
    fun turns(sessionId: Long): List<Turn>

    fun get(key: String): String?
    fun put(key: String, value: String?)

    /** Empties everything the module keeps. */
    fun wipe()
}

data class SessionRecord(
    val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    /** Frozen snapshot id or inline snapshot JSON, per the app's storage choice. */
    val snapshotJson: String,
)

data class Turn(
    val id: Long = 0,
    val sessionId: Long,
    /** "user" or "companion". */
    val role: String,
    val text: String,
    val at: Long,
)

class InMemoryModuleStore : ModuleStore {
    private val sessions = mutableListOf<SessionRecord>()
    private val turns = mutableListOf<Turn>()
    private val kv = mutableMapOf<String, String>()
    private var nextSessionId = 1L
    private var nextTurnId = 1L

    @Synchronized override fun openSession(s: SessionRecord): Long {
        val id = nextSessionId++
        sessions += s.copy(id = id)
        return id
    }

    @Synchronized override fun closeSession(id: Long, endedAt: Long) {
        val i = sessions.indexOfFirst { it.id == id }
        if (i >= 0) sessions[i] = sessions[i].copy(endedAt = endedAt)
    }

    @Synchronized override fun session(id: Long) = sessions.firstOrNull { it.id == id }
    @Synchronized override fun sessions() = sessions.toList()

    @Synchronized override fun addTurn(t: Turn): Long {
        val id = nextTurnId++
        turns += t.copy(id = id)
        return id
    }

    @Synchronized override fun turns(sessionId: Long) = turns.filter { it.sessionId == sessionId }

    @Synchronized override fun get(key: String) = kv[key]
    @Synchronized override fun put(key: String, value: String?) {
        if (value == null) kv.remove(key) else kv[key] = value
    }

    @Synchronized override fun wipe() {
        sessions.clear()
        turns.clear()
        kv.clear()
    }
}
