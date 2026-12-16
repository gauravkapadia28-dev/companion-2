package com.companion2.module

/**
 * Where a session takes its snapshot from. In the one-way split this is the stored,
 * already-validated copy the companion app pushed in through the receive activity;
 * there is no live read from the companion app and no write back.
 */
interface CompanionPort {
    fun snapshot(now: Long): SessionSnapshot?
}