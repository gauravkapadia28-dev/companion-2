package com.companion2.module

/**
 * The one-way boundary at the module's exit. Everything a session produced stays in the module's
 * own store; the only thing that can leave is an [OutboundDigest], and it leaves only through here.
 *
 * The default policy is [Policy.SEALED]: nothing reaches the companion at all. [Policy.DIGEST]
 * lets through a metadata digest whose summary is stripped of anything explicit by [LeakFilter];
 * a summary that trips the filter is dropped to a bare metadata digest (times and counts only).
 */
class OutboundBoundary(private val policy: Policy = Policy.SEALED) {

    enum class Policy { SEALED, DIGEST }

    fun outbound(digest: OutboundDigest): OutboundDigest? = when (policy) {
        Policy.SEALED -> null
        Policy.DIGEST -> {
            val clean = if (digest.summary.isBlank()) "" else LeakFilter.clean(digest.summary)
            digest.copy(summary = clean)
        }
    }
}

/**
 * A last-resort compiled-code filter, in the spirit of the companion app's SafetyFloor: no config
 * file can weaken it, because it runs after every other step. It is deliberately broad, so a plain
 * sentence survives but anything carrying explicit terms is cut whole rather than partially.
 */
object LeakFilter {
    val TERMS = listOf(
        "anal", "blowjob", "clit", "cock", "cum", "cunnilingus", "dick", "erotic", "fellatio",
        "fetish", "fuck", "genitals", "handjob", "hardcore", "horny", "jerk off", "labia",
        "masturbat", "nipple", "nude", "naked", "orgasm", "penis", "porn", "pussy", "semen",
        "sex", "sexual", "slut", "threesome", "vagina", "vulva",
    )

    private val regexes = TERMS.map { Regex("(?i)" + Regex.escape(it)) }

    /** The summary if none of the terms appear in it, else "" so only metadata is handed over. */
    fun clean(summary: String): String =
        if (regexes.any { it.containsMatchIn(summary) }) "" else summary

    fun trips(text: String): Boolean = regexes.any { it.containsMatchIn(text) }
}
