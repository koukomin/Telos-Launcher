package de.mm20.launcher2.base

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

object LauncherStartupGuard {
    private val status = MutableStateFlow<Boolean?>(null)
    val safeMode = status.asStateFlow()
    private val storageLock = Any()

    // Called before regular launcher initialization. Start the preference read off Main.
    fun start(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            synchronized(storageLock) {
                status.value = runCatching { recoverNativeCrashAndTrackStart(context) }.getOrDefault(false)
            }
            delay((STARTUP_WINDOW_MS - uptime()).coerceAtLeast(0))
            synchronized(storageLock) {
                runCatching {
                    val current = read(context)
                    val healthy = current.healthyBoot()
                    if (healthy != current) save(context, healthy)
                }
            }
        }
    }

    // Only the terminating thread waits, and the wait is bounded. Disk writes stay off Main.
    fun recordCrash(context: Context, throwable: Throwable) {
        val elapsed = uptime()
        if (elapsed !in 0 until STARTUP_WINDOW_MS) return
        val now = System.currentTimeMillis()
        val task = FutureTask {
            synchronized(storageLock) {
                val current = read(context)
                val next = current.crash(elapsed, now)
                if (next != current) save(context, next, Log.getStackTraceString(throwable).take(16_384))
            }
        }
        Thread(task, "TelosStartupCrash").start()
        task.get(600, TimeUnit.MILLISECONDS)
    }

    suspend fun report(context: Context): String? = withContext(Dispatchers.IO) {
        prefs(context).getString("report", null)
    }

    suspend fun exit(context: Context): Boolean = withContext(Dispatchers.IO) {
        synchronized(storageLock) {
            runCatching {
                save(context, read(context).exitSafeMode()).also { if (it) status.value = false }
            }.getOrDefault(false)
        }
    }

    private fun recoverNativeCrashAndTrackStart(context: Context): Boolean {
        var current = read(context)
        val store = prefs(context)
        val previousPid = store.getInt("pid", 0)
        val previousStart = store.getLong("process_started_at", 0L)
        if (!current.safeMode && previousPid != 0 && previousStart != 0L && Build.VERSION.SDK_INT >= 30) {
            val exit = runCatching {
                context.getSystemService(ActivityManager::class.java)
                    ?.getHistoricalProcessExitReasons(context.packageName, previousPid, 4)
                    ?.firstOrNull {
                        it.processName == context.packageName &&
                            it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE &&
                            it.timestamp - previousStart in 0 until STARTUP_WINDOW_MS
                    }
            }.getOrNull()
            if (exit != null) {
                current = current.crash(exit.timestamp - previousStart, exit.timestamp)
                save(context, current, exit.description?.take(16_384) ?: "Native crash")
            }
        }
        store.edit().putInt("pid", Process.myPid())
            .putLong("process_started_at", System.currentTimeMillis() - uptime()).commit()
        return current.safeMode
    }

    private fun uptime() = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
    private fun prefs(context: Context) = context.getSharedPreferences("telos_startup_guard", Context.MODE_PRIVATE)
    private fun read(context: Context): StartupCrashState = prefs(context).let {
        StartupCrashState(it.getLong("last_crash", -1L).takeUnless { time -> time < 0 }, it.getBoolean("safe_mode", false))
    }

    private fun save(context: Context, state: StartupCrashState, report: String? = null): Boolean =
        prefs(context).edit().apply {
            putLong("last_crash", state.lastCrashAt ?: -1L)
            putBoolean("safe_mode", state.safeMode)
            if (report != null) putString("report", report)
            else if (!state.safeMode && state.lastCrashAt == null) remove("report")
        }.commit()
}
