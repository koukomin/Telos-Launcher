package de.mm20.launcher2.memory

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryTrimPolicyTest {
    @Test fun visibilityIsNotCriticalMemoryPressure() {
        assertEquals(MemoryTrimAction.UI_HIDDEN, classifyMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertEquals(MemoryTrimAction.MODERATE, classifyMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertEquals(MemoryTrimAction.CRITICAL, classifyMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertEquals(MemoryTrimAction.CRITICAL, classifyMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
        assertEquals(MemoryTrimAction.NONE, classifyMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
    }
}
