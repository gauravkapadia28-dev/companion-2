package com.companion2.module

import kotlinx.serialization.Serializable

/**
 * One private session with the companion's likeness. A session opens by taking a read-only
 * snapshot through the [CompanionPort]; from then on nothing reads the companion again until the
 * session closes. Turns live only in the [ModuleStore]. On exit the [OutboundBoundary] decides
 * what, if anything, the companion is told.
 */
class SessionManager(
    private val port: CompanionPort,
    private val store: ModuleStore,
    private val gate: AdultGate,
    private val boundary: OutboundBoundary,
    private val prompts: PromptPack,
    private val model: ModelClient,
    private val clock: () -> Long,
    private val config: ModuleConfig = ModuleConfig(),
) {

    /** Opens a session; fails while the gate is locked or the companion has no character yet. */
    fun enter(now: Long = clock()): Long {
        gate.requireOpen(now)
        val snapshot = port.snapshot(now)
            ?: error("the companion has no character yet; set one up in the companion app first")
        return store.openSession(SessionRecord(startedAt = now, snapshotJson = contractJson.encodeToString(SessionSnapshot.serializer(), snapshot)))
    }

    /** Sends one message and returns the reply. The pair is stored in the module's store only. */
    suspend fun turn(sessionId: Long, userText: String, now: Long = clock()): String {
        val session = store.session(sessionId) ?: error("no session $sessionId")
        val snapshot = contractJson.decodeFromString(SessionSnapshot.serializer(), session.snapshotJson)
        val prior = store.turns(sessionId)
        store.addTurn(Turn(sessionId = sessionId, role = ROLE_USER, text = userText, at = now))

        val history = prior.joinToString("\n") { "${if (it.role == ROLE_USER) snapshot.persona.userName.ifBlank { "You" } else snapshot.persona.name.ifBlank { "Them" } }: ${it.text}" }
        val system = PromptPack.fill(prompts.sessionSystem, mapOf(
            "persona" to renderPersona(snapshot),
            "relationship" to renderRelationship(snapshot),
            "memories" to snapshot.memories.joinToString("\n") { "- ${it.text}" },
            "transcript" to snapshot.recentTranscript.joinToString("\n") { "${it.role}: ${it.text}" },
            "history" to history,
        ))
        val reply = model.complete(
            model = config.model,
            system = system,
            messages = listOf(userText),
            maxTokens = config.maxTokens,
            temperature = config.temperature,
        )
        recordSpend(reply.costUsd)
        store.addTurn(Turn(sessionId = sessionId, role = ROLE_COMPANION, text = reply.text, at = clock()))
        return reply.text
    }

    /**
     * Closes the session and hands the companion whatever the boundary allows: nothing under the
     * sealed policy, else a digest whose summary has passed the leak filter.
     */
    fun exit(sessionId: Long, now: Long = clock()) {
        val session = store.session(sessionId) ?: error("no session $sessionId")
        store.closeSession(sessionId, now)
        val digest = OutboundDigest(
            startedAt = session.startedAt,
            endedAt = now,
            turns = store.turns(sessionId).count { it.role == ROLE_USER },
        )
        boundary.outbound(digest)?.let { port.applyDigest(it) }
    }

    /** What the module has spent in total, kept in the module's own store. */
    fun spendUsd(): Double = store.get(KEY_SPEND)?.toDoubleOrNull() ?: 0.0

    private fun recordSpend(cost: Double) {
        store.put(KEY_SPEND, (spendUsd() + cost).toString())
    }

    private fun renderPersona(s: SessionSnapshot): String = buildString {
        appendLine("name: ${s.persona.name}")
        appendLine("you text with: ${s.persona.userName}")
        appendLine("relationship: ${s.persona.relationship} (${s.persona.stage})")
        if (s.persona.personality.isNotBlank()) appendLine("personality: ${s.persona.personality}")
        if (s.persona.values.isNotBlank()) appendLine("values: ${s.persona.values}")
        if (s.persona.interests.isNotBlank()) appendLine("interests: ${s.persona.interests}")
        if (s.persona.voiceNotes.isNotBlank()) appendLine("voice: ${s.persona.voiceNotes}")
    }.trim()

    private fun renderRelationship(s: SessionSnapshot): String = buildString {
        appendLine("warmth: ${s.relationship.warmth}")
        appendLine("trust: ${s.relationship.trust}")
        appendLine("stage: ${s.relationship.stage}")
        if (s.relationship.notes.isNotBlank()) appendLine("notes: ${s.relationship.notes}")
    }.trim()

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_COMPANION = "companion"
        const val KEY_SPEND = "spend.totalUsd"
    }
}

@Serializable
data class ModuleConfig(
    val model: String = "deepseek-flash",
    val maxTokens: Int = 800,
    val temperature: Double = 0.9,
)
