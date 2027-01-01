package de.mm20.launcher2.store.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDiffTest {
    @Test
    fun detectsNewDangerousPermissionAndSignerChange() {
        val diff = UpdateDiff.compute(
            installedPermissions = listOf("android.permission.INTERNET"),
            candidatePermissions = listOf("android.permission.INTERNET", "android.permission.RECORD_AUDIO"),
            installedSigners = listOf("aa"), candidateSigners = listOf("bb"),
            installedVersionCode = 10, candidateVersionCode = 11,
            installedSizeBytes = 100, candidateSizeBytes = 130,
        )
        assertEquals(listOf("android.permission.RECORD_AUDIO"), diff.addedDangerousPermissions)
        assertTrue(diff.signerChanged)
        assertTrue(diff.hasRiskyChange)
        assertEquals(1L, diff.versionCodeDelta)
        assertEquals(30L, diff.sizeDeltaBytes)
    }

    @Test
    fun cleanUpdateIsNotRisky() {
        val diff = UpdateDiff.compute(
            listOf("a"), listOf("a"), listOf("s"), listOf("s"), 1, 2, null, null,
        )
        assertFalse(diff.hasRiskyChange)
        val trust = TrustBreakdown.evaluate(true, true, true, diff, true, null)
        assertTrue(trust.all { it.positive })
    }
    @Test fun unknownPermissionsAreNotPositiveEvidence() {
        val diff = UpdateDiff.compute(null, listOf("android.permission.RECEIVE_SMS"), null, null, null, null, null, null)
        val factor = TrustBreakdown.evaluate(true, null, null, diff, false, null).first { it.id == "permissions" }
        org.junit.Assert.assertFalse(factor.positive)
        org.junit.Assert.assertFalse(diff.permissionsComparable)
        org.junit.Assert.assertFalse(diff.signersComparable)
    }
}
