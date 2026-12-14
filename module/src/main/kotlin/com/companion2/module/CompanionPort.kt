package com.companion2.module

/**
 * The one door between the companion app and this module, implemented by the app side
 * (see IntimacyBridge in the companion repo). Reads only, except [applyDigest], which the
 * outbound boundary calls with whatever passed it.
 */
interface CompanionPort {
    /** A fresh snapshot for a session about to start, or null when the companion has no character yet. */
    fun snapshot(now: Long): SessionSnapshot?

    /**
     * Hands a session's digest back to the companion. The companion decides what it keeps; it must
     * never keep more than the digest's fields. Only called when the outbound policy allows it.
     */
    fun applyDigest(digest: OutboundDigest)
}
