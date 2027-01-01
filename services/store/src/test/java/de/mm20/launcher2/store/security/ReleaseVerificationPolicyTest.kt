package de.mm20.launcher2.store.security

import de.mm20.launcher2.store.model.ReleaseArtifact
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CancellationException

class ReleaseVerificationPolicyTest {
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val artifact = ReleaseArtifact("v1", 1, 3, "https://example.test/a.apk", sha256 = digest)

    @Test fun cachedAssetCannotSilentlyChange() {
        assertTrue(ReleaseVerificationPolicy.sameAsset(artifact, artifact))
        assertTrue(ReleaseVerificationPolicy.sameAsset(artifact.copy(sha256 = null), artifact))
        assertFalse(ReleaseVerificationPolicy.sameAsset(artifact, artifact.copy(sha256 = null)))
        assertFalse(ReleaseVerificationPolicy.sameAsset(artifact, artifact.copy(versionCode = null)))
        assertFalse(ReleaseVerificationPolicy.sameAsset(artifact, artifact.copy(downloadUrl = artifact.downloadUrl + "?changed")))
        assertFalse(ReleaseVerificationPolicy.sameAsset(artifact, artifact.copy(size = 4)))
        assertFalse(ReleaseVerificationPolicy.sameAsset(artifact, artifact.copy(version = "v2")))
    }

    @Test fun digestOmittedByRoomDoesNotInvalidateAnIdenticalRequest() {
        assertTrue(ReleaseVerificationPolicy.sameStoredRelease(artifact, artifact.copy(sha256 = null)))
        assertTrue(ReleaseVerificationPolicy.sameStoredRelease(artifact.copy(sha256 = null), artifact))
        assertFalse(ReleaseVerificationPolicy.sameStoredRelease(artifact, artifact.copy(sha256 = "f".repeat(64))))
        assertFalse(ReleaseVerificationPolicy.sameStoredRelease(artifact, artifact.copy(size = 4)))
        assertFalse(ReleaseVerificationPolicy.sameStoredRelease(artifact, null))
        assertTrue(ReleaseVerificationPolicy.sameStoredRelease(null, null))
    }

    @Test fun streamingHashAndCancellation() {
        val file = File.createTempFile("store-digest", ".apk")
        try {
            file.writeText("abc")
            val actual = ReleaseVerificationPolicy.sha256(file) {}
            assertTrue(ReleaseVerificationPolicy.digestMatches(digest, actual))
            assertFalse(ReleaseVerificationPolicy.digestMatches("invalid", actual))
            assertFalse(ReleaseVerificationPolicy.digestMatches(digest, null))
            assertThrows(CancellationException::class.java) {
                ReleaseVerificationPolicy.sha256(file) { throw CancellationException() }
            }
            file.delete()
            assertNull(ReleaseVerificationPolicy.sha256(file) {})
        } finally { file.delete() }
    }
}
