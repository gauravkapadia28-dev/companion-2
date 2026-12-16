package com.companion2.app.share

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Accepts a caller only when it is com.companionapp, its UID maps to that package, and
 * its current signing certificate's SHA-256 equals [ShareContract.TRUSTED_CERT_SHA256].
 * Anything else is rejected before the payload is even looked at.
 */
object CallerVerifier {

    /** Pure package-name gate; returns null when the package name is the trusted one. */
    fun checkPackage(callingPackage: String?): String? {
        if (callingPackage.isNullOrBlank()) return "not started for result"
        if (callingPackage != ShareContract.TRUSTED_PACKAGE) return "caller not trusted"
        return null
    }

    /** Returns null when the caller is trusted, otherwise a short rejection reason. */
    fun verify(context: Context, callingPackage: String?, callingUid: Int?): String? {
        checkPackage(callingPackage)?.let { return it }
        val pkg = callingPackage ?: return "not started for result"

        val pm = context.packageManager
        if (callingUid != null && callingUid >= 0) {
            val packagesForUid = runCatching { pm.getPackagesForUid(callingUid) }.getOrNull()
            if (packagesForUid == null || pkg !in packagesForUid) return "caller mismatch"
        }

        val digests = try {
            signerDigests(pm, pkg)
        } catch (_: Exception) {
            return "cannot read caller"
        }
        if (digests.isEmpty()) return "caller unsigned"
        if (digests.none { sha256Hex(it) == ShareContract.TRUSTED_CERT_SHA256 }) return "signature mismatch"
        return null
    }

    private fun signerDigests(pm: PackageManager, packageName: String): List<ByteArray> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info.signingInfo?.apkContentsSigners ?: return emptyList()
            return signers.map { it.toByteArray() }
        }
        @Suppress("DEPRECATION")
        val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        @Suppress("DEPRECATION")
        val signatures = info.signatures ?: return emptyList()
        return signatures.map { it.toByteArray() }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
