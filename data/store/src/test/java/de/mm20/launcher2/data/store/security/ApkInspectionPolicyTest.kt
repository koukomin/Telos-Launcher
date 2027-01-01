package de.mm20.launcher2.data.store.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.util.concurrent.CancellationException

class ApkInspectionPolicyTest {
    private fun single(current: String, vararg history: String) =
        ApkSignerIdentity(setOf(current), history.toSet(), false)

    @Test
    fun currentSignerEqualityIsNotJustAnIntersection() {
        val a = ApkSignerIdentity(setOf("a", "b"), emptySet(), true)
        val same = ApkSignerIdentity(setOf("b", "a"), emptySet(), true)
        val different = ApkSignerIdentity(setOf("a", "c"), emptySet(), true)
        assertEquals(ApkSignerComparison.SAME_CURRENT_SIGNERS, compareApkSigners(a, same, false))
        assertEquals(ApkSignerComparison.DIFFERENT_SIGNERS, compareApkSigners(a, different, false))
        assertEquals(ApkSignerComparison.DIFFERENT_SIGNERS, compareApkSigners(a, single("a"), false))
    }

    @Test
    fun rotationEvidenceDoesNotClaimInstallEligibility() {
        val old = single("old", "old")
        val rotated = single("new", "old", "new")
        assertEquals(ApkSignerComparison.RELATED_LINEAGE, compareApkSigners(rotated, old, false))
        assertEquals(ApkSignerComparison.RELATED_LINEAGE, compareApkSigners(old, rotated, false))
        val unrelatedCurrent = single("other", "old", "other")
        assertEquals(ApkSignerComparison.DIFFERENT_SIGNERS, compareApkSigners(rotated, unrelatedCurrent, false))
    }

    @Test
    fun unavailableDataNeverClaimsVerification() {
        val signer = single("a")
        assertEquals(ApkSignerComparison.UNVERIFIABLE, compareApkSigners(null, signer, false))
        assertEquals(ApkSignerComparison.UNVERIFIABLE, compareApkSigners(signer, null, false))
        assertEquals(ApkSignerComparison.NO_VISIBLE_INSTALLED_APP, compareApkSigners(signer, null, true))
        assertEquals(ApkSignerComparison.UNVERIFIABLE, compareApkSigners(null, null, true))
        assertEquals(
            ApkSignerComparison.UNVERIFIABLE,
            compareApkSigners(ApkSignerIdentity(emptySet(), emptySet(), false), signer, false),
        )
        assertEquals(
            ApkSignerComparison.UNVERIFIABLE,
            compareApkSigners(ApkSignerIdentity(setOf("a"), emptySet(), true), signer, false),
        )
    }

    @Test
    fun installPreflightRejectsUnsignedAndReverseRotation() {
        val old = single("old", "old")
        val rotated = single("new", "old", "new")
        val sibling = single("sibling", "old", "sibling")
        assertEquals(false, canPreflightInstallSigner(null, null, true, false))
        assertEquals(true, canPreflightInstallSigner(old, null, true, false))
        assertEquals(false, canPreflightInstallSigner(old, null, true, true))
        assertEquals(false, canPreflightInstallSigner(old, null, false, false))
        assertEquals(true, canPreflightInstallSigner(rotated, old, false, true))
        assertEquals(false, canPreflightInstallSigner(old, rotated, false, true))
        assertEquals(false, canPreflightInstallSigner(sibling, rotated, false, true))
        val multi = ApkSignerIdentity(setOf("old", "other"), emptySet(), true)
        assertEquals(false, canPreflightInstallSigner(multi, old, false, true))
        assertEquals(true, canPreflightInstallSigner(multi, multi, false, true))
    }

    @Test
    fun hashesActualFileBytesAndReturnsUnknownWhenUnreadable() {
        val file = File.createTempFile("apk-review-", ".apk")
        try {
            file.writeText("abc")
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            assertEquals(expected, sha256File(file))
            assertEquals(expected, sha256Hex("abc".toByteArray()))
            file.delete()
            assertNull(sha256File(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun hashingDoesNotSwallowCancellation() {
        val file = File.createTempFile("apk-review-", ".apk")
        try {
            file.writeText("abc")
            assertThrows(CancellationException::class.java) {
                sha256File(file) { throw CancellationException() }
            }
        } finally {
            file.delete()
        }
    }
}
