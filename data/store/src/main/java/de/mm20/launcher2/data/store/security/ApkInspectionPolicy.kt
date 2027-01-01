package de.mm20.launcher2.data.store.security

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Describes what the platform exposed, not whether an APK is trusted or eligible for an update. */
enum class ApkSignerComparison {
    SAME_CURRENT_SIGNERS,
    RELATED_LINEAGE,
    DIFFERENT_SIGNERS,
    NO_VISIBLE_INSTALLED_APP,
    UNVERIFIABLE,
}

internal data class ApkSignerIdentity(
    val current: Set<String>,
    val history: Set<String>,
    val multipleSigners: Boolean,
)

internal fun compareApkSigners(
    archive: ApkSignerIdentity?,
    installed: ApkSignerIdentity?,
    installedNotVisible: Boolean,
): ApkSignerComparison {
    if (archive == null || !archive.hasConsistentCurrentSet()) return ApkSignerComparison.UNVERIFIABLE
    if (installedNotVisible) return ApkSignerComparison.NO_VISIBLE_INSTALLED_APP
    if (installed == null || !installed.hasConsistentCurrentSet()) return ApkSignerComparison.UNVERIFIABLE
    if (archive.current == installed.current) return ApkSignerComparison.SAME_CURRENT_SIGNERS

    // A package signed by multiple signers needs the complete current set, not just an
    // intersection. Certificate rotation is defined for single-signer packages only.
    if (archive.multipleSigners || installed.multipleSigners ||
        archive.current.size != 1 || installed.current.size != 1
    ) return ApkSignerComparison.DIFFERENT_SIGNERS

    // An observed rotation history is evidence of a relationship, not permission to
    // upgrade or downgrade. Android's installer checks proof/capabilities and eligibility.
    if (archive.current.single() in installed.history ||
        installed.current.single() in archive.history
    ) return ApkSignerComparison.RELATED_LINEAGE

    return ApkSignerComparison.DIFFERENT_SIGNERS
}

/** Conservative preflight; Android still validates rotation capabilities at install. */
internal fun canPreflightInstallSigner(
    archive: ApkSignerIdentity?,
    installed: ApkSignerIdentity?,
    installedNotVisible: Boolean,
    requireInstalled: Boolean,
): Boolean {
    if (archive == null || !archive.hasConsistentCurrentSet()) return false
    if (installedNotVisible) return !requireInstalled
    if (installed == null || !installed.hasConsistentCurrentSet()) return false
    if (archive.current == installed.current) return true
    if (archive.multipleSigners || installed.multipleSigners) return false
    return archive.current.single() in archive.history &&
        installed.current.single() in archive.history
}

private fun ApkSignerIdentity.hasConsistentCurrentSet(): Boolean =
    if (multipleSigners) current.size > 1 else current.size == 1

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toLowerHex()

internal fun sha256File(file: File, checkCancelled: () -> Unit = {}): String? = try {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            checkCancelled()
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
    }
    checkCancelled()
    digest.digest().toLowerHex()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

private fun ByteArray.toLowerHex(): String = buildString(size * 2) {
    val digits = "0123456789abcdef"
    for (byte in this@toLowerHex) {
        val value = byte.toInt() and 0xff
        append(digits[value ushr 4])
        append(digits[value and 0xf])
    }
}
