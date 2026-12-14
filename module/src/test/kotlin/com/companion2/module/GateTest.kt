package com.companion2.module

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GateTest {

    private val store = InMemoryModuleStore()

    private fun gate(now: () -> Long) = AdultGate(store, now)

    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun lockedUntilConfirmedAndUnlocked() {
        var now = 1000L
        val g = gate { now }
        assertFalse(g.isOpen())
        g.confirmAdult()
        assertFalse(g.isOpen())
        assertFalse(g.unlock(at = now + hour))
        now += day + hour
        assertTrue(g.unlock(at = now))
        assertTrue(g.isOpen())
    }

    @Test
    fun unlockCannotRushTheCooldown() {
        val g = gate { 0L }
        g.confirmAdult()
        assertFalse(g.unlock(at = AdultGate.DEFAULT_COOLDOWN_MS - 1))
        assertTrue(g.unlock(at = AdultGate.DEFAULT_COOLDOWN_MS))
    }

    @Test
    fun unlockLapsesAfterThirtyDays() {
        val g = gate { 0L }
        g.confirmAdult()
        assertTrue(g.unlock(at = day))
        assertFalse(g.isOpen(at = day + AdultGate.OPEN_FOR_MS + 1))
    }

    @Test
    fun lockResetsBothConfirmations() {
        val g = gate { 0L }
        g.confirmAdult()
        g.unlock(at = day)
        g.lock()
        assertFalse(g.isOpen())
        assertFalse(g.unlock(at = day * 2))
    }

    @Test
    fun requireOpenExplainsItself() {
        val g = gate { 0L }
        try {
            g.requireOpen()
            assertTrue(false, "should have thrown")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("locked"))
        }
        assertEquals(null, store.get(AdultGate.KEY_UNLOCKED_AT))
    }
}
