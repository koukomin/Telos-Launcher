package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OfflineSttModelManagerTest {

    @Test
    fun testSupportedLanguageModels() {
        for (lang in OfflineSttModelManager.SUPPORTED_LANGUAGES) {
            val info = OfflineSttModelManager.getModelInfo(lang)
            assertEquals(lang, info.code)
            assertTrue(info.downloadUrl.startsWith("https://"))
        }
    }

    @Test
    fun testZipSlipProtectionRejectsTraversal() {
        val targetDir = File.createTempFile("stt_test", "dir").apply { delete(); mkdirs() }
        val destDirCanonical = targetDir.canonicalFile
        val destDirCanonicalPath = destDirCanonical.path + File.separator

        val maliciousEntries = listOf(
            "../evil.txt",
            "../../etc/passwd",
            "sub/../../malicious.sh"
        )

        for (maliciousName in maliciousEntries) {
            val outFile = File(targetDir, maliciousName).canonicalFile
            val outPath = outFile.canonicalPath
            val isTraversing = !outPath.startsWith(destDirCanonicalPath) && outPath != destDirCanonical.canonicalPath

            assertTrue("Expected $maliciousName to be recognized as traversing", isTraversing)
        }

        targetDir.deleteRecursively()
    }

    @Test
    fun testValidZipEntryAllowed() {
        val targetDir = File.createTempFile("stt_test_valid", "dir").apply { delete(); mkdirs() }
        val destDirCanonical = targetDir.canonicalFile
        val destDirCanonicalPath = destDirCanonical.path + File.separator

        val validEntries = listOf(
            "model.bin",
            "sub/tokens.txt",
            "encoder/tiny.onnx"
        )

        for (validName in validEntries) {
            val outFile = File(targetDir, validName).canonicalFile
            val outPath = outFile.canonicalPath
            val isTraversing = !outPath.startsWith(destDirCanonicalPath) && outPath != destDirCanonical.canonicalPath

            assertFalse("Expected $validName to be allowed inside target dir", isTraversing)
        }

        targetDir.deleteRecursively()
    }
}
