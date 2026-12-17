package de.mm20.launcher2.appmanagement.shizuku

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import de.mm20.launcher2.coroutines.TelosDispatchers
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Local, bounded diagnostic events. Never store commands, endpoints, codes or raw error text. */
object TelosShizukuDiagnostics {
    internal enum class Event {
        BINDER_RECEIVED, BINDER_LOST, REATTACH_SUCCEEDED, REATTACH_NO_BINDER,
        WATCHDOG_STARTED, WATCHDOG_DISABLED, WATCHDOG_STOPPED, WATCHDOG_START_REJECTED,
        WATCHDOG_FOREGROUND_REJECTED, WATCHDOG_CHECK_FAILED, WATCHDOG_REBOOT_START,
        WATCHDOG_NO_LEASE_START, WATCHDOG_REATTACH_START, START_SUCCEEDED, START_FAILED, STOP_REQUESTED,
        WIRELESS_DEBUGGING_DISABLED,
    }

    private const val MAX_EVENTS = 32
    private const val LOG_TAIL_BYTES = 16_384L
    private val lock = Any()
    private val _report = MutableStateFlow("")
    val report = _report.asStateFlow()

    private fun prefs(context: Context) =
        context.getSharedPreferences("telos_shizuku_diagnostics", Context.MODE_PRIVATE)

    internal fun record(context: Context, event: Event) {
        runCatching {
            synchronized(lock) {
                val prefs = prefs(context)
                val previous = prefs.getString("events", "").orEmpty()
                if (previous.lineSequence().lastOrNull()?.endsWith(" ${event.name}") != true) {
                    val updated = (previous.lineSequence().filter(String::isNotBlank).toList() +
                        "${Instant.now()} ${event.name}").takeLast(MAX_EVENTS).joinToString("\n")
                    prefs.edit().putString("events", updated).apply()
                    publish(updated)
                }
            }
        }
    }

    private var platformEvidence = ""

    /** Re-read on opening Diagnostics and after a binder loss, not on every watchdog heartbeat. */
    suspend fun refresh(context: Context) = withContext(TelosDispatchers.Disk) {
        val app = context.applicationContext
        val evidence = runCatching {
            val logs = app.externalMediaDirs.filterNotNull() + listOfNotNull(app.getExternalFilesDir(null))
            val serverEvents = logs.flatMap { directory ->
                val log = File(directory, "starter.log")
                if (!log.isFile) emptyList() else runCatching {
                    RandomAccessFile(log, "r").use { input ->
                        val length = input.length()
                        val size = minOf(length, LOG_TAIL_BYTES).toInt()
                        input.seek(length - size)
                        val bytes = ByteArray(size)
                        input.readFully(bytes)
                        serverEvents(bytes.decodeToString()).toList()
                    }
                }.getOrDefault(emptyList())
            }.distinct().sorted().takeLast(8)
            val exit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    app.getSystemService(ActivityManager::class.java)
                        ?.getHistoricalProcessExitReasons(app.packageName, 0, 8)
                        ?.firstOrNull { it.processName == app.applicationInfo.processName }
                        ?.let { "${Instant.ofEpochMilli(it.timestamp)} TELOS_APP_EXIT reason=${it.reason} status=${it.status}" }
                }.getOrNull()
            } else null
            (listOfNotNull(exit) + serverEvents).joinToString("\n")
        }.getOrDefault("")
        runCatching {
            synchronized(lock) {
                platformEvidence = evidence
                publish(prefs(app).getString("events", "").orEmpty())
            }
        }
        Unit
    }

    // Only classify known server lines; never copy file contents or full stack traces to the report.
    private val logLine = Regex("""^(\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}) server\(\d+\): (.*)$""")
    private val missing = Regex("""system service (package|activity|user|appops) is gone; this process cannot go on""")
    private val hung = Regex("""the main thread has not answered for \d+ ms""")

    internal fun serverEvents(text: String): Sequence<String> = text.lineSequence().mapNotNull { line ->
        val (date, message) = logLine.matchEntire(line)?.destructured ?: return@mapNotNull null
        val event = when {
            missing.matches(message) -> "SERVER_SYSTEM_SERVICE_GONE " + missing.matchEntire(message)!!.groupValues[1]
            hung.matches(message) -> "SERVER_MAIN_THREAD_TIMEOUT"
            message == "Manager package is no longer installed; exiting" -> "SERVER_MANAGER_REMOVED"
            message == "Shizuku server inputs changed; reloading from the installed manager APK" -> "SERVER_UPGRADE_RELOAD"
            else -> return@mapNotNull null
        }
        "$date $event"
    }

    private fun publish(events: String) {
        _report.value = listOf(events, platformEvidence).filter(String::isNotBlank).joinToString("\n\n")
    }
}
