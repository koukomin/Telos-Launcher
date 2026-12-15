package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class ShizukuStarterCommandTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun preparesQuotedPathAndDetachesTheStarter() {
        assumeTrue(File("/bin/sh").canExecute())
        val source = folder.newFile("source with an ' apostrophe")
        source.writeText("#!/bin/sh\necho uncaptured\nsleep 4\n")
        val destination = folder.root.resolve("starter with spaces")
        val command = detachedShizukuStarter(
            prepareShizukuStarter(source.path, destination.path),
            quoteStarterArgument(destination.path),
        )

        val process = ProcessBuilder("/bin/sh", "-c", command).redirectErrorStream(true).start()
        assertTrue(process.waitFor(2, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue())
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(SHIZUKU_STARTER_LAUNCHED, output.trim())
        assertTrue(destination.canExecute())
    }

    @Test
    fun reportsCopyFailureAndDoesNotLaunchTheStarter() {
        assumeTrue(File("/bin/sh").canExecute())
        val source = folder.root.resolve("missing starter")
        val destination = folder.root.resolve("starter")
        val command = detachedShizukuStarter(
            prepareShizukuStarter(source.path, destination.path),
            "echo 'unexpected launch'",
        )

        val process = ProcessBuilder("/bin/sh", "-c", command).redirectErrorStream(true).start()
        assertTrue(process.waitFor(2, TimeUnit.SECONDS))
        assertEquals(1, process.exitValue())
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertTrue("Cannot copy or chmod the Shizuku starter" in output)
        assertFalse(SHIZUKU_STARTER_LAUNCHED in output)
    }

    @Test
    fun automaticLaunchPreservesExistingServerAndQuotesApkPath() {
        assumeTrue(File("/bin/sh").canExecute())
        val starter = folder.newFile("starter with spaces")
        starter.writeText("#!/bin/sh\nprintf '%s\\n' \"\$@\"\n")
        assertTrue(starter.setExecutable(true))
        val apk = folder.root.resolve("path with 'quote'/base.apk").path

        fun arguments(preserve: Boolean): List<String> {
            val command = shizukuStarterLaunch(starter.path, apk, preserve)
            val process = ProcessBuilder("/bin/sh", "-c", command).redirectErrorStream(true).start()
            assertTrue(process.waitFor(2, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            return process.inputStream.bufferedReader().readLines()
        }

        assertEquals(listOf("--apk=$apk", "--keep-existing"), arguments(true))
        assertEquals(listOf("--apk=$apk"), arguments(false))
    }
}
