package de.mm20.launcher2.ui.desktopmode

import android.app.ActivityManager
import android.content.Context
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RunningTaskInfo(
    val taskId: Int,
    val packageName: String,
)

class DesktopRunningTasksTracker(context: Context) {
    // applicationContext only: retaining the Activity (LocalContext) leaked it
    // for the lifetime of the poller.
    private val activityManager =
        context.applicationContext.getSystemService<ActivityManager>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _runningTasks = MutableStateFlow<List<RunningTaskInfo>>(emptyList())
    val runningTasks = _runningTasks.asStateFlow()

    init {
        scope.launch {
            while (isActive) {
                updateRunningTasks()
                delay(1000)
            }
        }
    }

    /** Stops the 1s poller. Call from DisposableEffect when the taskbar leaves composition. */
    fun stop() {
        scope.cancel()
    }

    private fun updateRunningTasks() {
        val tasks = mutableListOf<RunningTaskInfo>()
        try {
            @Suppress("DEPRECATION")
            val recentTasks = activityManager?.getRecentTasks(15, ActivityManager.RECENT_IGNORE_UNAVAILABLE)
            recentTasks?.forEach { taskInfo ->
                val component = taskInfo.baseIntent?.component
                if (component != null && taskInfo.id >= 0) {
                    tasks.add(
                        RunningTaskInfo(
                            taskId = taskInfo.id,
                            packageName = component.packageName
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Ignore SecurityExceptions
        }
        // distinct filtering by packageName
        _runningTasks.value = tasks.distinctBy { it.packageName }
    }
    
    fun bringTaskToFront(taskId: Int) {
        try {
            activityManager?.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_WITH_HOME)
        } catch (e: Exception) {
            // Ignore
        }
    }
}
