package com.companion2.module

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoundaryTest {

    private fun digest(summary: String = "") =
        OutboundDigest(startedAt = 100, endedAt = 200, turns = 4, summary = summary)

    @Test
    fun sealedLetsNothingThrough() {
        assertNull(OutboundBoundary(OutboundBoundary.Policy.SEALED).outbound(digest("a plain evening")))
    }

    @Test
    fun digestPolicyPassesCleanMetadata() {
        val out = OutboundBoundary(OutboundBoundary.Policy.DIGEST).outbound(digest())
        assertEquals(4, out?.turns)
        assertEquals(100, out?.startedAt)
    }

    @Test
    fun digestPolicyKeepsAPlainSummary() {
        val out = OutboundBoundary(OutboundBoundary.Policy.DIGEST).outbound(digest("they spent a quiet evening together"))
        assertEquals("they spent a quiet evening together", out?.summary)
    }

    @Test
    fun digestPolicyDropsAnExplicitSummaryToMetadataOnly() {
        val out = OutboundBoundary(OutboundBoundary.Policy.DIGEST).outbound(digest("explicit things happened"))
        assertTrue(LeakFilter.trips("explicit things happened"))
        assertEquals("", out?.summary)
        assertEquals(4, out?.turns)
    }
}

class LeakFilterTest {

    @Test
    fun plainSentencesPass() {
        assertFalse(LeakFilter.trips("we talked late into the night and it felt close"))
        assertFalse(LeakFilter.trips("a lazy Sunday, texts about breakfast"))
    }

    @Test
    fun explicitTermsTrip() {
        assertTrue(LeakFilter.trips("They had sex."))
        assertTrue(LeakFilter.trips("SEXUAL content"))
    }
}
