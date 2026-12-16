package com.companion2.app.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CallerVerifierTest {

    @Test
    fun nullOrBlankCallerIsRejected() {
        assertEquals("not started for result", CallerVerifier.checkPackage(null))
        assertEquals("not started for result", CallerVerifier.checkPackage(""))
        assertEquals("not started for result", CallerVerifier.checkPackage("   "))
    }

    @Test
    fun foreignCallerIsRejected() {
        assertEquals("caller not trusted", CallerVerifier.checkPackage("com.example.other"))
        assertEquals("caller not trusted", CallerVerifier.checkPackage("com.companionapp.spoof"))
    }

    @Test
    fun companionAppPackagePasses() {
        assertNull(CallerVerifier.checkPackage("com.companionapp"))
    }

    @Test
    fun pinnedConstantsAreWellFormed() {
        assertEquals("com.companionapp", ShareContract.TRUSTED_PACKAGE)
        val pinned = ShareContract.TRUSTED_CERT_SHA256
        assertEquals(64, pinned.length)
        assertEquals(pinned.lowercase(), pinned)
        assertEquals(true, pinned.all { it in "0123456789abcdef" })
    }

    @Test
    fun sha256HexMatchesKnownVector() {
        // SHA-256 of the ASCII bytes "abc".
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            CallerVerifier.sha256Hex("abc".toByteArray()),
        )
    }
}
