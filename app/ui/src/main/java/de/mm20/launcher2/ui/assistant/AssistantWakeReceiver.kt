package de.mm20.launcher2.ui.assistant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import de.mm20.launcher2.freeze.AppFreezeState
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.freeze.RefreezeSessionManager
import de.mm20.launcher2.preferences.ui.AgentSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * One-shot scheduled wake: unfreeze an explicitly selected assistant and start a
 * refreeze session without launching its UI. Android clears these alarms on reboot.
 */
class AssistantWakeReceiver : BroadcastReceiver(), KoinComponent {
    private val freezeManager: FreezeManager by inject()
    private val refreezeSessions: RefreezeSessionManager by inject()
    private val agentSettings: AgentSettings by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return
        val firstInstall = intent.getLongExtra(EXTRA_FIRST_INSTALL, -1L)
        if (intent.action != ACTION_WAKE || intent.data != wakeUri(pkg) ||
            pkg == context.packageName || firstInstall <= 0
        ) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Refuse stale alarms after uninstall/reinstall, or after the user hides/removes
                // the assistant. The chooser previously had to explicitly schedule this package.
                if (installedSince(context, pkg) != firstInstall) return@launch
                if (pkg in agentSettings.assistantHidden.first()) return@launch
                val custom = agentSettings.assistantCustomPackages.first()
                if (AssistantDetection.detect(context, custom) { freezeManager.freezeState(it).name }
                        .none { it.packageName == pkg }
                ) return@launch
                val prior = freezeManager.freezeState(pkg)
                if (prior != AppFreezeState.Normal &&
                    freezeManager.unfreezeForSession(pkg)
                ) {
                    refreezeSessions.beginSession(pkg, prior, reason = "scheduled-wake")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed/stale wake must not crash the launcher or claim a successful thaw.
                android.util.Log.w("AssistantWake", "Scheduled wake did not complete")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_WAKE = "de.mm20.launcher2.assistant.SCHEDULED_WAKE"
        private const val EXTRA_PACKAGE = "de.mm20.launcher2.assistant.WAKE_PACKAGE"
        private const val EXTRA_FIRST_INSTALL = "de.mm20.launcher2.assistant.WAKE_FIRST_INSTALL"

        private fun wakeUri(packageName: String): Uri =
            Uri.Builder().scheme("telos-assistant").authority("wake").appendPath(packageName).build()

        private fun installedSince(context: Context, packageName: String): Long? =
            runCatching {
                val info = context.packageManager.getPackageInfo(
                    packageName, PackageManager.MATCH_DISABLED_COMPONENTS,
                )
                info.firstInstallTime.takeIf {
                    it > 0 && (info.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_INSTALLED != 0
                }
            }.getOrNull()

        fun schedule(context: Context, packageName: String, atEpochMs: Long): Boolean {
            if (packageName == context.packageName || atEpochMs <= System.currentTimeMillis()) return false
            val firstInstall = installedSince(context, packageName) ?: return false
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
            return runCatching {
                // PendingIntent extras do not participate in identity. The distinct data URI
                // prevents colliding package hash codes from replacing another app's alarm.
                val intent = Intent(context, AssistantWakeReceiver::class.java)
                    .setAction(ACTION_WAKE)
                    .setData(wakeUri(packageName))
                    .putExtra(EXTRA_PACKAGE, packageName)
                    .putExtra(EXTRA_FIRST_INSTALL, firstInstall)
                val pending = PendingIntent.getBroadcast(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                // Inexact wake needs no exact-alarm permission.
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pending)
                true
            }.getOrDefault(false)
        }
    }
}
