package de.mm20.launcher2.store.security

import de.mm20.launcher2.store.model.ReleaseArtifact
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal object ReleaseVerificationPolicy {
    fun sameAsset(cached: ReleaseArtifact, fresh: ReleaseArtifact): Boolean =
        cached.version == fresh.version && cached.downloadUrl == fresh.downloadUrl &&
            (cached.versionCode == null || cached.versionCode == fresh.versionCode) &&
            (cached.size == null || cached.size == fresh.size) &&
            (cached.sha256 == null || cached.sha256.equals(fresh.sha256, ignoreCase = true))

    /**
     * Room's current schema omits sha256. Compare every persisted field exactly while
     * rejecting conflicting known digests, and retain any digest from the original request.
     */
    fun sameStoredRelease(request: ReleaseArtifact?, stored: ReleaseArtifact?): Boolean {
        if (request == null || stored == null) return request == stored
        return request.copy(sha256 = null) == stored.copy(sha256 = null) &&
            (request.sha256 == null || stored.sha256 == null ||
                request.sha256.equals(stored.sha256, ignoreCase = true))
    }

    fun sha256(file: File, checkCancelled: () -> Unit): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        checkCancelled()
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    fun digestMatches(expected: String, actual: String?): Boolean =
        expected.matches(Regex("[a-fA-F0-9]{64}")) && expected.equals(actual, ignoreCase = true)
}
