package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import de.mm20.launcher2.services.speech.OfflineSttModelManager

class OfflineSttModelManagerTest {

    @Test
    fun testSupportedLanguageModels() {
        for (lang in OfflineSttModelManager.SUPPORTED_LANGUAGES) {
            val info = OfflineSttModelManager.getModelInfo(lang)
            if (info != null) {
                assertEquals(lang, info.code)
                assertTrue(info.downloadUrl.startsWith("https://"))
            } else {
                fail("Supported language $lang missing model info")
            }
        }
    }

    @Test
    fun regionalLanguagesUseTheSameModelArchive() {
        val supported = OfflineSttModelManager.SUPPORTED_LANGUAGES
        assertEquals(supported.size, supported.distinct().size)
        for (language in supported) {
            val base = OfflineSttModelManager.getModelInfo(language)
            val regional = OfflineSttModelManager.getModelInfo(language.uppercase(java.util.Locale.ROOT) + "-US")
            assertEquals(base?.downloadUrl, regional?.downloadUrl)
        }
    }

    @Test
    fun testZipSlipProtectionRejectsTraversal() {
        val targetDir = File.createTempFile("stt_test", "dir").apply { delete(); mkdirs() }
        val destPath = targetDir.toPath().toAbsolutePath().normalize()

        val maliciousEntries = listOf(
            "../evil.txt",
            "../../etc/passwd",
            "sub/../../malicious.sh"
        )

        for (maliciousName in maliciousEntries) {
            val outPath = destPath.resolve(maliciousName).normalize()
            val isTraversing = !outPath.startsWith(destPath)

            assertTrue("Expected $maliciousName to be recognized as traversing", isTraversing)
        }

        targetDir.deleteRecursively()
    }

    @Test
    fun testValidZipEntryAllowed() {
        val targetDir = File.createTempFile("stt_test_valid", "dir").apply { delete(); mkdirs() }
        val destPath = targetDir.toPath().toAbsolutePath().normalize()

        val validEntries = listOf(
            "model.bin",
            "sub/tokens.txt",
            "encoder/tiny.onnx"
        )

        for (validName in validEntries) {
            val outPath = destPath.resolve(validName).normalize()
            val isTraversing = !outPath.startsWith(destPath)

            assertFalse("Expected $validName to be allowed inside target dir", isTraversing)
        }

        targetDir.deleteRecursively()
    }
}
