package com.companion2.module

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatActionsTest {

    private class ChatPort : CompanionPort {
        override fun snapshot(now: Long): SessionSnapshot? = SessionSnapshot(
            persona = PersonaSnapshot(name = "Sam", userName = "G"),
            takenAt = now,
        )
    }

    private class ChatModel : ModelClient {
        var calls = 0
        var lastMessages: List<ChatMessage>? = null
        var lastMaxTokens: Int? = null
        var lastTemperature: Double? = null
        var nextReply = "generated reply"
        var costUsd = 0.001
        var failNext = false

        override suspend fun complete(
            model: String,
            system: String,
            messages: List<ChatMessage>,
            maxTokens: Int,
            temperature: Double,
        ): ModelReply {
            calls++
            lastMessages = messages
            lastMaxTokens = maxTokens
            lastTemperature = temperature
            if (failNext) {
                failNext = false
                throw ModelException("model down", status = 500, reason = "server_error")
            }
            return ModelReply(
                text = nextReply,
                promptTokens = 10,
                completionTokens = 5,
                costUsd = costUsd,
                latencyMs = 4,
            )
        }
    }

    private class Harness(unlock: Boolean = true) {
        val store = InMemoryModuleStore()
        val port = ChatPort()
        val model = ChatModel()
        var nowMs: Long = 0
        val gate = AdultGate(store.gateStorage) { nowMs }
        val variant = store.createVariant(label = null, at = 0)
        val manager = SessionManager(
            port = port,
            store = store,
            gate = gate,
            prompts = PromptPack {
                if (it == "session_system.txt") {
                    "persona {{persona}} | relationship {{relationship}} | memories {{memories}} | transcript {{transcript}} | history {{history}}"
                } else {
                    null
                }
            },
            model = model,
            clock = { nowMs },
            variantId = variant.variantId,
        )

        init {
            if (unlock) gate.confirmAdult(at = nowMs)
        }
    }

    @Test
    fun greetingIsGeneratedOnceAndCached() = runTest {
        val h = Harness()
        val id = h.manager.enter()

        val greeting = assertNotNull(h.manager.ensureGreeting(id))
        assertEquals(SessionManager.ROLE_COMPANION, greeting.role)
        assertEquals("generated reply", greeting.text)

        val turns = h.store.turns(h.variant.variantId, id)
        assertEquals(1, turns.size)
        assertEquals(SessionManager.ROLE_COMPANION, turns.single().role)
        assertEquals("generated reply", h.store.get(h.variant.variantId, SessionManager.KEY_GREETING))
        assertTrue(h.manager.spendUsd() > 0.0)

        val callsAfterFirst = h.model.calls
        h.store.deleteTurn(h.variant.variantId, greeting.id)

        val cached = assertNotNull(h.manager.ensureGreeting(id))
        assertEquals("generated reply", cached.text)
        assertEquals(callsAfterFirst, h.model.calls)
    }

    @Test
    fun greetingGateClosedReturnsNullWithoutModelCall() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.gate.lock()
        assertNull(h.manager.ensureGreeting(id))
        assertEquals(0, h.model.calls)

        val h2 = Harness()
        val id2 = h2.manager.enter()
        h2.manager.turn(id2, "hi")
        val callsBefore = h2.model.calls
        assertNull(h2.manager.ensureGreeting(id2))
        assertEquals(callsBefore, h2.model.calls)
    }

    @Test
    fun greetingModelFailureIsFailSoft() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.model.failNext = true

        assertNull(h.manager.ensureGreeting(id))
        assertTrue(h.store.turns(h.variant.variantId, id).isEmpty())
        assertEquals(0.0, h.manager.spendUsd(), 1e-9)
    }

    @Test
    fun regenerateReplacesLastCompanionTurn() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.model.nextReply = "r1"
        h.manager.turn(id, "hi")

        h.model.nextReply = "r2"
        val regenerated = h.manager.regenerate(id)
        assertEquals("r2", regenerated)

        val turns = h.store.turns(h.variant.variantId, id)
        assertEquals(2, turns.size)
        assertEquals(SessionManager.ROLE_COMPANION, turns.last().role)
        assertEquals("r2", turns.last().text)

        val messages = h.model.lastMessages ?: emptyList()
        assertEquals(ChatMessage("user", "hi"), messages.last())
        assertTrue(messages.none { it.role == "assistant" && it.content == "r1" })
    }

    @Test
    fun regenerateRequiresGateAndPrecedingUserTurn() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.gate.lock()
        assertFailsWith<IllegalStateException> { h.manager.regenerate(id) }

        val h2 = Harness()
        val id2 = h2.manager.enter()
        h2.manager.ensureGreeting(id2)
        assertFailsWith<IllegalArgumentException> { h2.manager.regenerate(id2) }
    }

    @Test
    fun regenerateModelFailureKeepsOldTurn() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.model.nextReply = "r1"
        h.manager.turn(id, "hi")
        val before = h.store.turns(h.variant.variantId, id).last().text

        h.model.failNext = true
        assertFailsWith<ModelException> { h.manager.regenerate(id) }

        val turns = h.store.turns(h.variant.variantId, id)
        assertEquals(2, turns.size)
        assertEquals(before, turns.last().text)
    }

    @Test
    fun editUserTurnEditsOwnTurnOnly() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")

        val turns = h.store.turns(h.variant.variantId, id)
        val userTurn = turns.first { it.role == SessionManager.ROLE_USER }
        val companionTurn = turns.first { it.role == SessionManager.ROLE_COMPANION }

        val edited = assertNotNull(h.manager.editUserTurn(id, userTurn.id, "edited"))
        assertEquals("edited", edited.text)

        assertNull(h.manager.editUserTurn(id, companionTurn.id, "nope"))
        val after = h.store.turns(h.variant.variantId, id).first { it.id == companionTurn.id }
        assertEquals(companionTurn.text, after.text)
    }

    @Test
    fun editAndDeleteRejectEndedSession() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        val userTurn = h.store.turns(h.variant.variantId, id).first { it.role == SessionManager.ROLE_USER }
        h.manager.exit(id)

        assertFailsWith<IllegalStateException> { h.manager.editUserTurn(id, userTurn.id, "edited") }
        assertFailsWith<IllegalStateException> { h.manager.deleteTurn(id, userTurn.id) }

        val h2 = Harness()
        val id2 = h2.manager.enter()
        h2.manager.turn(id2, "hi")
        val turnsBefore = h2.store.turns(h2.variant.variantId, id2)
        val userTurn2 = turnsBefore.first { it.role == SessionManager.ROLE_USER }

        assertTrue(h2.manager.deleteTurn(id2, userTurn2.id))
        assertEquals(turnsBefore.size - 1, h2.store.turns(h2.variant.variantId, id2).size)
    }

    @Test
    fun deleteSessionDelegates() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        val otherId = h.manager.enter()
        h.manager.turn(otherId, "yo")

        assertTrue(h.manager.deleteSession(id))
        assertNull(h.store.session(h.variant.variantId, id))
        assertTrue(h.store.turns(h.variant.variantId, id).isEmpty())
        assertNull(h.store.get(h.variant.variantId, SessionManager.sessionSpendKey(id)))
        assertNull(h.store.get(h.variant.variantId, SessionManager.sessionUnknownKey(id)))

        assertNotNull(h.store.session(h.variant.variantId, otherId))
        assertEquals(2, h.store.turns(h.variant.variantId, otherId).size)
    }

    @Test
    fun clearUnknownCostClearsMarker() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.store.put(h.variant.variantId, SessionManager.sessionUnknownKey(id), "1")

        assertTrue(h.manager.clearUnknownCost(id))
        assertNull(h.store.get(h.variant.variantId, SessionManager.sessionUnknownKey(id)))
    }

    @Test
    fun generationSettingsDefaultAndClamp() {
        val h = Harness()
        assertEquals(0.9, h.manager.generationTemperature(), 1e-9)
        assertEquals(800, h.manager.generationMaxTokens())

        h.manager.setGenerationTemperature(9.0)
        assertEquals(1.5, h.manager.generationTemperature(), 1e-9)

        h.manager.setGenerationTemperature(-1.0)
        assertEquals(0.0, h.manager.generationTemperature(), 1e-9)

        h.manager.setGenerationMaxTokens(5)
        assertEquals(100, h.manager.generationMaxTokens())

        h.manager.setGenerationMaxTokens(99999)
        assertEquals(1600, h.manager.generationMaxTokens())

        h.manager.setGenerationTemperature(null)
        assertEquals(0.9, h.manager.generationTemperature(), 1e-9)
    }

    @Test
    fun generationSettingsAreUsedByTurn() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.setGenerationTemperature(0.3)
        h.manager.setGenerationMaxTokens(150)

        h.manager.turn(id, "hi")

        assertEquals(0.3, h.model.lastTemperature ?: Double.NaN, 1e-9)
        assertEquals(150, h.model.lastMaxTokens)
    }
}