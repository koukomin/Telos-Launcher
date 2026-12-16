package de.mm20.launcher2.ui.performance

import android.os.HandlerThread
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerFrameMonitorTest {
    @Test fun shortScrollsReuseWorkerAndDisablingReleasesIt() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                var created = 0
                val monitor = DrawerFrameMonitor(activity) {
                    created++
                    HandlerThread("DrawerFrameMonitorTest")
                }
                val scroll = Any()
                monitor.setEnabled(true)
                monitor.setResumed(true)
                monitor.setScrolling(scroll, true)
                monitor.setScrolling(scroll, false)
                monitor.setScrolling(scroll, true)
                assertEquals(1, created)
                monitor.setEnabled(false)
                monitor.setEnabled(true)
                assertEquals(2, created)
                monitor.dispose()
            }
        }
    }
}
