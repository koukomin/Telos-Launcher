package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TelosShizukuAutomationReceiverTest {
    private val shellAction = "de.mm20.launcher2.action.SHIZUKU_EXEC_SHELL"

    @Test fun legacyAndUnknownExplicitBroadcastsAreIgnoredBeforeAccessingContext() {
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = error("Unexpected automation action")
        }
        val receiver = TelosShizukuAutomationReceiver()
        receiver.onReceive(context, Intent(shellAction).setClassName("example", receiver.javaClass.name)
            .putExtra("command", "id"))
        receiver.onReceive(context, Intent("unrelated.action"))
        receiver.onReceive(context, null)
    }

    @Suppress("DEPRECATION")
    @Test fun manifestResolvesStartAndStopButNotShell() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun resolvesReceiver(action: String): Boolean = context.packageManager
            .queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            .any { it.activityInfo.name == TelosShizukuAutomationReceiver::class.java.name }

        assertTrue(resolvesReceiver(TelosShizukuAutomationReceiver.ACTION_START))
        assertTrue(resolvesReceiver(TelosShizukuAutomationReceiver.ACTION_STOP))
        assertFalse(resolvesReceiver(shellAction))
    }
}
