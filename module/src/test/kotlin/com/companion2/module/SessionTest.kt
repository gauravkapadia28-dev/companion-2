package com.companion2.module

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The app side stands in for the real IntimacyBridge; it records every digest it is handed. */
class FakePort : CompanionPort {
    var hasCharacter: Boolean = true
    var snapshotCount = 0
    val digests = mutableListOf<OutboundDigest>()

    override fun snapshot(now: Long): SessionSnapshot? {
        if (!hasCharacter) return null
        snapshotCount++
        return SessionSnapshot(
            persona = PersonaSnapshot(name = "Sam", userName = "G", relationship = "partner", stage = "close"),
            relationship = RelationshipState(warmth = 70, trust = 80),
            memories = listOf(MemoryLine("they moved in together in March", kind = "event", importance = 5)),
            recentTranscript = listOf(TranscriptLine("user", "hey", 10), TranscriptLine("companion", "hey you", 11)),
            takenAt = now,
        )
    }

    override fun applyDigest(digest: OutboundDigest) {
        digests += digest
    }
}

class FakeModel : ModelClient {
    var calls = 0
    var lastSystem: String? = null
    var reply: String = "there you are"

    override suspend fun complete(model: String, system: String, messages: List<String>, maxTokens: Int, temperature: Double): ModelReply {
        calls++
        lastSystem = system
        return ModelReply(text = reply, promptTokens = 10, completionTokens = 5, costUsd = 0.001, latencyMs = 4)
    }
}

class SessionTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 2 * day

    private class Harness(policy: OutboundBoundary.Policy, hasCharacter: Boolean = true) {
        private val day = 24L * 60 * 60 * 1000
        private val now = 2 * day

        val store = InMemoryModuleStore()
        val port = FakePort().apply { this.hasCharacter = hasCharacter }
        val model = FakeModel()
        val gate = AdultGate(store) { now }
        val manager = SessionManager(
            port = port,
            store = store,
            gate = gate,
            boundary = OutboundBoundary(policy),
            prompts = PromptPack {
                if (it == "session_system.txt") "persona {{persona}} | relationship {{relationship}} | memories {{memories}} | transcript {{transcript}} | history {{history}}" else null
            },
            model = model,
            clock = { now },
        )

        init {
            gate.confirmAdult(at = 0)
            gate.unlock(at = day)
        }
    }

    @Test
    fun lockedModuleCannotOpenASession() {
        val store = InMemoryModuleStore()
        val manager = SessionManager(
            port = FakePort(), store = store, gate = AdultGate(store) { 0L },
            boundary = OutboundBoundary(), prompts = PromptPack { null }, model = FakeModel(), clock = { 0L },
        )
        val e = runCatching { manager.enter() }.exceptionOrNull()
        assertTrue(e is IllegalStateException && e.message!!.contains("locked"))
        assertEquals(0, store.sessions().size)
    }

    @Test
    fun noCharacterYetFailsClearly() {
        val h = Harness(OutboundBoundary.Policy.SEALED, hasCharacter = false)
        val e = runCatching { h.manager.enter() }.exceptionOrNull()
        assertTrue(e is IllegalStateException && e.message!!.contains("no character"))
        assertEquals(0, h.store.sessions().size)
    }

    @Test
    fun turnStoresBothSidesInModuleStoreOnly() = runTest {
        val h = Harness(OutboundBoundary.Policy.SEALED)
        val id = h.manager.enter()
        assertEquals("there you are", h.manager.turn(id, "hey you"))
        assertEquals(listOf("user", "companion"), h.store.turns(id).map { it.role })
        assertEquals(1, h.port.snapshotCount)
        assertEquals(0, h.port.digests.size)
    }

    @Test
    fun systemPromptCarriesTheSnapshot() = runTest {
        val h = Harness(OutboundBoundary.Policy.SEALED)
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        val system = h.model.lastSystem!!
        assertTrue(system.contains("name: Sam"))
        assertTrue(system.contains("they moved in together in March"))
        assertTrue(system.contains("user: hey"))
    }

    @Test
    fun systemPromptCarriesTheRunningHistory() = runTest {
        val h = Harness(OutboundBoundary.Policy.SEALED)
        val id = h.manager.enter()
        h.manager.turn(id, "first message")
        h.manager.turn(id, "second message")
        assertTrue(h.model.lastSystem!!.contains("G: first message"))
    }

    @Test
    fun sealedExitTellsTheCompanionNothing() {
        val h = Harness(OutboundBoundary.Policy.SEALED)
        val id = h.manager.enter()
        h.manager.exit(id)
        assertEquals(0, h.port.digests.size)
        assertTrue(h.store.session(id)!!.endedAt != null)
    }

    @Test
    fun digestExitHandsOnlyMetadata() {
        val h = Harness(OutboundBoundary.Policy.DIGEST)
        val id = h.manager.enter()
        h.manager.exit(id)
        assertEquals(1, h.port.digests.size)
        val d = h.port.digests.first()
        assertEquals(0, d.turns)
        assertEquals("", d.summary)
        assertEquals(now, d.endedAt)
    }

    @Test
    fun spendAccumulatesInModuleStore() = runTest {
        val h = Harness(OutboundBoundary.Policy.SEALED)
        val id = h.manager.enter()
        h.manager.turn(id, "one")
        h.manager.turn(id, "two")
        assertEquals(0.002, h.manager.spendUsd(), 1e-9)
    }
}
