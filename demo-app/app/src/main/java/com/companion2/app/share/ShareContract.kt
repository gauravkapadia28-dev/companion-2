package com.companion2.app.share

/**
 * The one-way sharing contract between companion-app (com.companionapp) and this app.
 *
 * companion-app starts [ReceiveCompanionActivity] with an explicit intent via
 * startActivityForResult and puts:
 *   - [EXTRA_MODE]          "SEND" (first share) or "UPDATE" (replace the stored copy)
 *   - [EXTRA_SNAPSHOT_JSON] the exact IntimacyBridge.snapshotJson payload
 *
 * This app answers with a result code and:
 *   - [EXTRA_RESULT]        "OK" | "DUPLICATE" | "REJECTED"
 *   - [EXTRA_REASON]        a short human-readable reason (always for REJECTED, informative for DUPLICATE)
 *
 * Result codes: Activity.RESULT_OK (-1) = OK, 1 = DUPLICATE, 0 = REJECTED.
 * REJECTED uses RESULT_CANCELED so an unanswered or crashed call can never read as OK.
 *
 * Nothing else is ever sent back, and companion-app never pulls: no service, provider or
 * receiver exists in this app.
 */
object ShareContract {
    const val TRUSTED_PACKAGE = "com.companionapp"

    /** SHA-256 of companion-app's signing certificate (pinned; a mismatch sends nothing). */
    const val TRUSTED_CERT_SHA256 = "89f2805f3fbc4e55ac7b1e08268fba0199cf705ea88ecdfd84316f4913558f33"

    const val EXTRA_MODE = "com.companion2.extra.MODE"
    const val MODE_SEND = "SEND"
    const val MODE_UPDATE = "UPDATE"
    const val EXTRA_SNAPSHOT_JSON = "com.companion2.extra.SNAPSHOT_JSON"

    const val EXTRA_RESULT = "com.companion2.extra.RESULT"
    const val EXTRA_REASON = "com.companion2.extra.REASON"
    const val RESULT_OK_STRING = "OK"
    const val RESULT_DUPLICATE_STRING = "DUPLICATE"
    const val RESULT_REJECTED_STRING = "REJECTED"

    const val RESULT_CODE_DUPLICATE = 1
    const val RESULT_CODE_REJECTED = 0
}
