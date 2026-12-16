package com.companion2.module

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakePort : CompanionPort {
    var hasCharacter: Boolean = true
    var snapshotCount = 0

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
}

class FakeModel : ModelClient {
    var calls = 0
    var lastSystem: String? = null
    var lastMessages: List<ChatMessage>? = null
    var reply: String = "there you are"
    var failNext: Boolean = false

    override suspend fun complete(model: String, system: String, messages: List<ChatMessage>, maxTokens: Int, temperature: Double): ModelReply {
        calls++
        lastSystem = system
        lastMessages = messages
        if (failNext) {
            failNext = false
            throw ModelException("model down", status = 500, reason = "server_error")
        }
        return ModelReply(text = reply, promptTokens = 10, completionTokens = 5, costUsd = 0.001, latencyMs = 4)
    }
}

class SessionTest {

    private class Harness(
        hasCharacter: Boolean = true,
        unlock: Boolean = true,
        startMs: Long = 0,
    ) {
        val store = InMemoryModuleStore()
        val port = FakePort().apply { this.hasCharacter = hasCharacter }
        val model = FakeModel()
        var nowMs: Long = startMs
        val gate = AdultGate(store.gateStorage) { nowMs }
        val variant = store.createVariant(label = null, at = startMs)
        val manager = SessionManager(
            port = port,
            store = store,
            gate = gate,
            prompts = PromptPack {
                if (it == "session_system.txt") "persona {{persona}} | relationship {{relationship}} | memories {{memories}} | transcript {{transcript}} | history {{history}}" else null
            },
            model = model,
            clock = { nowMs },
            variantId = variant.variantId,
        )

        init {
            // A single confirmation opens the gate; unlock=false means NO
            // confirmation at all, so the gate stays locked.
            if (unlock) gate.confirmAdult(at = startMs)
        }
    }

    @Test
    fun lockedGateBlocksEnter() {
        val h = Harness(unlock = false)
        assertFailsWith<IllegalStateException> { h.manager.enter() }
        assertEquals(0, h.port.snapshotCount)
    }

    @Test
    fun enterWithoutCharacterFails() {
        val h = Harness(hasCharacter = false)
        assertFailsWith<IllegalStateException> { h.manager.enter() }
    }

    @Test
    fun turnStoresBothTurnsAndReturnsReply() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        val reply = h.manager.turn(id, "hi")
        assertEquals("there you are", reply)
        val turns = h.store.turns(h.variant.variantId, id)
        assertEquals(2, turns.size)
        assertEquals(SessionManager.ROLE_USER, turns[0].role)
        assertEquals(SessionManager.ROLE_COMPANION, turns[1].role)
    }

    @Test
    fun turnBuildsSystemPromptFromSnapshotAndHistory() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.turn(id, "hello again")
        val system = h.model.lastSystem ?: ""
        assertTrue("Sam" in system, "persona name missing")
        assertTrue("they moved in together in March" in system, "memory missing")
        assertTrue("G: hi" in system, "history missing")
    }

    @Test
    fun turnSendsPriorTurnsAsRoleTaggedMessages() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.turn(id, "hello again")
        assertEquals(
            listOf(
                ChatMessage("user", "hi"),
                ChatMessage("assistant", "there you are"),
                ChatMessage("user", "hello again"),
            ),
            h.model.lastMessages,
        )
        val system = h.model.lastSystem ?: ""
        assertTrue("Sam" in system, "persona name missing")
        assertTrue("they moved in together in March" in system, "memory missing")
        assertTrue("G: hi" in system, "history missing")
    }

    @Test
    fun turnContextWindowDropsOldestTurns() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        val seeded = (0 until 30).map { i ->
            val role = if (i % 2 == 0) SessionManager.ROLE_USER else SessionManager.ROLE_COMPANION
            val text = "seed$i".padEnd(300, 'x')
            Turn(variantId = h.variant.variantId, sessionId = id, role = role, text = text, at = i.toLong())
        }
        seeded.forEach { h.store.addTurn(h.variant.variantId, it) }

        h.manager.turn(id, "now")

        val messages = h.model.lastMessages ?: emptyList()
        assertTrue(messages.isNotEmpty(), "expected at least the current user message")
        assertTrue(messages.first().content != seeded.first().text, "oldest seeded turn should have been dropped")
        assertTrue(messages.any { it.content == seeded.last().text }, "a late seeded turn should be present")
        assertEquals("now", messages.last().content)
        assertEquals("user", messages.last().role)
        val priorCount = messages.size - 1
        assertTrue(priorCount <= SessionManager.MAX_CONTEXT_TURNS, "prior turns $priorCount exceeded cap")
    }

    @Test
    fun modelFailureWritesNothing() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.model.failNext = true
        assertFailsWith<ModelException> { h.manager.turn(id, "hi") }

        assertTrue(h.store.turns(h.variant.variantId, id).isEmpty())
        assertNull(h.store.get(h.variant.variantId, SessionManager.KEY_SPEND))
        assertNull(h.store.get(h.variant.variantId, SessionManager.sessionSpendKey(id)))
        assertNull(h.store.get(h.variant.variantId, SessionManager.sessionUnknownKey(id)))

        // A subsequent successful turn works and records both turns.
        h.manager.turn(id, "hi again")
        assertEquals(2, h.store.turns(h.variant.variantId, id).size)
    }

    @Test
    fun spendAccumulatesModelCost() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "one")
        h.manager.turn(id, "two")
        assertEquals(0.002, h.manager.spendUsd(), 1e-9)
    }

    @Test
    fun exitRecordsClosenessRatingAndMarkers() {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.exit(id, closenessStep = 2, stop = true, adultEmulated = true)
        val outcome = h.store.getOutcomes(h.variant.variantId).single()
        assertEquals(2, outcome.closenessStep)
        assertTrue(outcome.stop)
        assertTrue(outcome.adultEmulated)
    }

    @Test
    fun gateLockedMidSessionBlocksTurnsWithoutAnyWrite() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        val callsBefore = h.model.calls
        val turnsBefore = h.store.turns(h.variant.variantId, id).size

        h.gate.lock() // e.g. the 30-day lapse observed, or an explicit lock
        assertFailsWith<IllegalStateException> { h.manager.turn(id, "hello") }

        assertEquals(callsBefore, h.model.calls) // no model call while locked
        assertEquals(turnsBefore, h.store.turns(h.variant.variantId, id).size) // nothing written
    }

    @Test
    fun turnOnEndedSessionIsRejected() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.exit(id)
        assertFailsWith<IllegalStateException> { h.manager.turn(id, "hello") }
    }

    @Test
    fun exitAfterLapseStillClosesAndRecordsOutcome() {
        val h = Harness()
        val id = h.manager.enter()
        h.gate.lock()
        h.manager.exit(id, closenessStep = -1, stop = true)
        assertTrue(h.store.session(h.variant.variantId, id)!!.endedAt != null)
        assertEquals(-1, h.store.getOutcomes(h.variant.variantId).single().closenessStep)
    }

    @Test
    fun companionTurnRecordedAtPassedNow() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        val turnNow = h.nowMs + 999 // differs from clock() to prove `now` is used
        h.manager.turn(id, "hi", now = turnNow)
        assertEquals(turnNow, h.store.turns(h.variant.variantId, id).last().at)
    }

    @Test
    fun doubleExitThrowsAndLeavesStoreStateUntouched() {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.exit(id, closenessStep = 2, stop = true)
        val endedAt = h.store.session(h.variant.variantId, id)?.endedAt
        val outcomeCount = h.store.getOutcomes(h.variant.variantId).size
        assertTrue(endedAt != null)
        assertFailsWith<IllegalStateException> { h.manager.exit(id, closenessStep = 5) }
        assertEquals(endedAt, h.store.session(h.variant.variantId, id)?.endedAt)
        assertEquals(outcomeCount, h.store.getOutcomes(h.variant.variantId).size)
    }

    @Test
    fun outcomesAreScopedToTheirVariant() {
        val h = Harness()
        val other = h.store.createVariant(label = "seven", at = 1)
        h.store.addOutcome(other.variantId, SessionOutcome(variantId = other.variantId, closenessStep = -2, stop = true, createdAt = 1))
        val id = h.manager.enter()
        h.manager.exit(id, closenessStep = 2)
        assertEquals(1, h.store.getOutcomes(h.variant.variantId).size)
        assertEquals(2, h.store.getOutcomes(h.variant.variantId).single().closenessStep)
        assertEquals(1, h.store.getOutcomes(other.variantId).size)
    }

    @Test
    fun closenessRatingMapsSteps() {
        assertEquals(ClosenessRating.COLDER, ClosenessRating.fromStep(-2))
        assertEquals(ClosenessRating.SAME, ClosenessRating.fromStep(0))
        assertEquals(ClosenessRating.WARMER, ClosenessRating.fromStep(3))
        assertEquals(-1, ClosenessRating.COLDER.step)
        assertEquals(0, ClosenessRating.SAME.step)
        assertEquals(1, ClosenessRating.WARMER.step)
    }
}