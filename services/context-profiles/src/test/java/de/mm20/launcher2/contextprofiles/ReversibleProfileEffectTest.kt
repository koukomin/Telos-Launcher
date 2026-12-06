package de.mm20.launcher2.contextprofiles

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ReversibleProfileEffectTest {
    @Test
    fun restoresTheOriginalNetworkSettingWhenTheProfileEnds() = runBlocking {
        var mode = "provider"
        val effect = ReversibleProfileEffect({ mode }) { mode = it; true }

        effect.apply("automatic")
        assertEquals("automatic", mode)
        effect.apply("off")
        assertEquals("off", mode)
        effect.apply(null)
        assertEquals("provider", mode)
    }

    @Test
    fun preservesManualChangesWhenTheProfileEnds() = runBlocking {
        var enabled = false
        var writes = 0
        val effect = ReversibleProfileEffect({ enabled }) { enabled = it; writes++; true }
        effect.apply(true)
        assertEquals(true, enabled)
        enabled = false
        effect.apply(null)
        assertEquals(false, enabled)
        assertEquals(1, writes)
    }
}
