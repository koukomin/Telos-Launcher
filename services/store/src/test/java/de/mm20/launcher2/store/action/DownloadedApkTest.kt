package de.mm20.launcher2.store.action

import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DownloadedApkTest {
    @Test fun cleansUpAfterValidationFails() = runBlocking {
        val apk = Files.createTempFile("telos-apk", ".apk").toFile()
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { withDownloadedApk(apk) { error("metadata unavailable") } }
        }
        assertEquals("metadata unavailable", error.message)
        assertFalse(apk.exists())
    }

    @Test fun cleansUpOnCancellationAndKeepsTheCancellation() = runBlocking {
        val apk = Files.createTempFile("telos-apk", ".apk").toFile()
        assertThrows(CancellationException::class.java) {
            runBlocking { withDownloadedApk(apk) { throw CancellationException("cancelled") } }
        }
        assertFalse(apk.exists())
    }

    @Test fun fileRemainsAvailableUntilInstallationReturns() = runBlocking {
        val apk = Files.createTempFile("telos-apk", ".apk").toFile()
        assertTrue(withDownloadedApk(apk) { apk.exists() })
        assertFalse(apk.exists())
    }
}
