package com.companion2.module

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrivateMemoryTest {

    private class MemoryPort : CompanionPort {
        override fun snapshot(now: Long): SessionSnapshot? = SessionSnapshot(
            persona = PersonaSnapshot(name = "Sam", userName = "G"),
            memories = listOf(MemoryLine("lives in Lyon", "fact", 3, 1)),
            takenAt = now,
        )
    }

    private class MemoryModel : ModelClient {
        var calls = 0
        var lastSystem: String? = null
        var lastMessages: List<ChatMessage>? = null
        var lastMaxTokens: Int? = null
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
            lastSystem = system
            lastMessages = messages
            lastMaxTokens = maxTokens
            if (failNext) {
                failNext = false
                throw ModelException("down", status = 500, reason = "server_error")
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

    private class Harness(includeSummaryTemplate: Boolean = true) {
        val store = InMemoryModuleStore()
        val port = MemoryPort()
        val model = MemoryModel()
        var nowMs: Long = 0
        val gate = AdultGate(store.gateStorage) { nowMs }
        val variant = store.createVariant(label = null, at = 0)
        val manager = SessionManager(
            port = port,
            store = store,
            gate = gate,
            prompts = PromptPack { name ->
                when (name) {
                    "session_system.txt" ->
                        "persona {{persona}} | memories {{memories}} | history {{history}} | transcript {{transcript}}"
                    "memory_summary.txt" ->
                        if (includeSummaryTemplate) "persona {{persona}} | transcript {{transcript}}" else null
                    else -> null
                }
            },
            model = model,
            clock = { nowMs },
            variantId = variant.variantId,
        )

        init {
            gate.confirmAdult(at = nowMs)
        }
    }

    @Test
    fun summarizeWithoutTemplateReturnsNull() = runTest {
        val h = Harness(includeSummaryTemplate = false)
        val id = h.manager.enter()

        assertNull(h.manager.summarizeSession(id))
        assertEquals(0, h.model.calls)
    }

    @Test
    fun summarizeGateClosedReturnsNull() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        val callsBefore = h.model.calls
        h.gate.lock()

        assertNull(h.manager.summarizeSession(id))
        assertEquals(callsBefore, h.model.calls)
    }

    @Test
    fun summarizeAppendsMemoryAndRecordsSpend() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.exit(id)
        h.model.nextReply = "They talked about the move."

        val summary = h.manager.summarizeSession(id)
        assertEquals("They talked about the move.", summary)

        val stored = h.store.get(h.variant.variantId, SessionManager.KEY_PRIVATE_MEMORY)
        assertNotNull(stored)
        assertTrue(stored.contains("They talked about the move."))
        assertTrue(h.manager.spendUsd() > 0.0)

        val system = h.model.lastSystem ?: ""
        assertTrue(system.contains("G: hi"))
        assertTrue(system.contains("Sam"))
        assertTrue((h.model.lastMaxTokens ?: Int.MAX_VALUE) <= 200)
    }

    @Test
    fun summarizeSessionWithoutTurnsReturnsNull() = runTest {
        val h = Harness()
        val id = h.manager.enter()

        assertNull(h.manager.summarizeSession(id))
        assertEquals(0, h.model.calls)
    }

    @Test
    fun summarizeModelFailureIsFailSoft() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.exit(id)
        h.model.failNext = true

        assertNull(h.manager.summarizeSession(id))
        assertNull(h.store.get(h.variant.variantId, SessionManager.KEY_PRIVATE_MEMORY))
    }

    @Test
    fun summarizeUnknownCostMarksAndReturnsNull() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.exit(id)
        h.model.costUsd = -1.0

        assertNull(h.manager.summarizeSession(id))
        val memory = h.store.get(h.variant.variantId, SessionManager.KEY_PRIVATE_MEMORY)
        assertTrue(memory == null || memory.isEmpty())
        assertNotNull(h.store.get(h.variant.variantId, SessionManager.sessionUnknownKey(id)))
    }

    @Test
    fun summarizeBlankReplyStoresNoMemory() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.exit(id)
        h.model.nextReply = "   "

        assertNull(h.manager.summarizeSession(id))
        val memory = h.store.get(h.variant.variantId, SessionManager.KEY_PRIVATE_MEMORY)
        assertTrue(memory == null || memory.isEmpty())
    }

    @Test
    fun privateMemoryCapsAtEightEntries() = runTest {
        val h = Harness()
        for (i in 1..9) {
            val id = h.manager.enter()
            h.model.nextReply = "reply"
            h.manager.turn(id, "hi")
            h.manager.exit(id)
            h.model.nextReply = "summary $i"
            assertEquals("summary $i", h.manager.summarizeSession(id))
        }

        val raw = h.store.get(h.variant.variantId, SessionManager.KEY_PRIVATE_MEMORY)
        assertNotNull(raw)
        val entries = Json.parseToJsonElement(raw).jsonArray
        assertEquals(SessionManager.MAX_PRIVATE_MEMORY_ENTRIES, entries.size)
        assertTrue(!raw.contains("summary 1"))
        assertTrue(raw.contains("summary 9"))
    }

    @Test
    fun privateMemoryRenderedInNextTurnsMemories() = runTest {
        val h = Harness()
        val id = h.manager.enter()
        h.manager.turn(id, "hi")
        h.manager.exit(id)
        h.model.nextReply = "They talked about the move."
        assertEquals("They talked about the move.", h.manager.summarizeSession(id))

        val id2 = h.manager.enter()
        h.model.nextReply = "hello"
        h.manager.turn(id2, "hi")

        val system = h.model.lastSystem ?: ""
        assertTrue(system.contains("From your private conversations:"))
        assertTrue(system.contains("They talked about the move."))
        assertTrue(system.contains("lives in Lyon"))
        assertTrue(system.contains("memories"))
    }
}