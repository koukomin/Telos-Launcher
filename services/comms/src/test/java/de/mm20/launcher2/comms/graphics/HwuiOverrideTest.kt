package de.mm20.launcher2.comms.graphics

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HwuiOverrideTest {
    @Test
    fun navigationCancellationDoesNotDiscardAnInFlightVerifiedChange() = runBlocking {
        withTimeout(5_000) {
            val propertyWritten = CompletableDeferred<Unit>()
            val verify = CompletableDeferred<Unit>()
            var saved = false
            val request = launch {
                applyVerifiedHwuiChange(
                    apply = {
                        propertyWritten.complete(Unit)
                        verify.await()
                        HwuiRenderer.Result.Applied
                    },
                    save = { saved = true },
                )
            }
            try {
                propertyWritten.await()
                request.cancel()
            } finally {
                verify.complete(Unit)
            }
            request.join()
            assertTrue(saved)
        }
    }

    @Test
    fun anUnverifiedChangeIsNeverSaved() = runBlocking {
        assertEquals(
            HwuiRenderer.Result.Unverified,
            applyVerifiedHwuiChange({ HwuiRenderer.Result.Unverified }, { error("save after failed read") }),
        )
    }

    @Test
    fun platformVulkanDefaultIsPositiveEvidenceEvenIfAndroidFeatureListIsIncomplete() {
        assertTrue(HwuiOverride.supportsVulkan(false, "true\n"))
        assertTrue(HwuiOverride.supportsVulkan(true, null))
        assertFalse(HwuiOverride.supportsVulkan(false, "false"))
        assertFalse(HwuiOverride.supportsVulkan(false, null))
    }

    @Test
    fun invalidModesDoNotProduceCommandsAndResetKeepsTheEmptyArgument() {
        assertEquals("skiavk", HwuiOverride.propertyValue(HwuiOverride.VULKAN))
        assertEquals("skiagl", HwuiOverride.propertyValue(HwuiOverride.OPENGL))
        assertEquals("adb shell 'setprop debug.hwui.renderer \"\"'", HwuiOverride.adbCommand(HwuiOverride.DEFAULT))
        assertNull(HwuiOverride.adbCommand("custom"))
    }

    @Test
    fun binderSuccessWithoutARealChangeFallsBackAndRequiresExactReadback() = runBlocking {
        var property = ""
        val calls = mutableListOf<String>()
        val verified = writeVerifiedHwuiOverride(
            "skiavk", { property },
            listOf(
                { calls += "binder"; property = "vulkan"; true },
                { value -> calls += "setprop"; property = value; true },
                { calls += "root"; false },
            ),
        )
        assertEquals(listOf("binder", "setprop"), calls)
        assertEquals("skiavk", property)
        assertTrue(verified)
    }

    @Test
    fun failedReadNeverConfirmsSystemDefault() = runBlocking {
        assertFalse(writeVerifiedHwuiOverride("", { null }, listOf({ true }, { true })))
    }

    @Test
    fun aVerifiedExistingOverrideDoesNotWriteAgainOnShizukuReconnect() = runBlocking {
        assertTrue(writeVerifiedHwuiOverride("skiagl", { "skiagl" }, listOf({ error("unexpected write") })))
    }
}
