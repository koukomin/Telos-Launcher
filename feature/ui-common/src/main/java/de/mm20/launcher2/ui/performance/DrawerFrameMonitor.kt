package de.mm20.launcher2.ui.performance

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import java.util.concurrent.atomic.AtomicBoolean
import org.koin.compose.koinInject

/** Only launcher activities opt into frame monitoring. */
interface DrawerFrameMonitorHost

val LocalDrawerFrameMonitor = staticCompositionLocalOf<DrawerFrameMonitor?> { null }

/** One monitor per launcher activity; it retains no frame history or user data. */
class DrawerFrameMonitor(
    private val activity: Activity,
    private val workerFactory: () -> HandlerThread = { HandlerThread("TelosDrawerFrames") },
) {
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val policy = ScrollFramePolicy()
    private val scrollers = mutableSetOf<Any>()
    private var enabled = false
    private var resumed = false
    private var listener: Window.OnFrameMetricsAvailableListener? = null
    private var thread: HandlerThread? = null
    private var session: AtomicBoolean? = null
    private val reset = Runnable { releaseWorker(); resetPolicy() }
    private val publisher = FrameWindowPublisher(
        post = { action -> main.post(action) },
        publish = { result -> reduced = result.reduced; DrawerPerformanceTelemetry.record(result) },
    )

    var reduced by mutableStateOf(false)
        private set

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) { stop(); releaseWorker(); resetPolicy() } else update()
    }

    fun setResumed(value: Boolean) {
        if (resumed == value) return
        resumed = value
        if (!value) { stop(); releaseWorker(); scrollers.clear(); resetPolicy() } else update()
    }

    fun setScrolling(token: Any, value: Boolean) {
        if (value) scrollers.add(token) else scrollers.remove(token)
        update()
    }

    private fun update() {
        if (enabled && resumed && scrollers.isNotEmpty()) start() else {
            stop()
            if (enabled && resumed) {
                main.removeCallbacks(reset)
                main.postDelayed(reset, 30_000L)
            }
        }
    }

    private fun start() {
        main.removeCallbacks(reset)
        if (listener != null) return
        val refreshRate = activity.window.decorView.display?.refreshRate?.takeIf { it > 0f } ?: 60f
        val refreshBudget = (1_000_000_000.0 / refreshRate).toLong()
        val active = AtomicBoolean(true)
        val epoch = publisher.epoch()
        val worker = thread ?: workerFactory().apply { start() }.also { thread = it }
        val callback = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            if (active.get()) {
                synchronized(lock) { if (active.get()) policy.noteDropped(dropped) }
                if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
                val duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                val deadline = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE)
                    .takeIf { it > 0 } ?: refreshBudget else refreshBudget
                val result = synchronized(lock) {
                    if (active.get()) policy.record(duration, deadline) else null
                }
                if (result != null) {
                    if (Log.isLoggable("TelosFrameStats", Log.DEBUG)) {
                        Log.d("TelosFrameStats", "frames=${result.frames} late=${result.lateFrames} mean_ns=${result.averageNanos} p95_ns=${result.percentile95Nanos} dropped_reports=${result.droppedReports} reduced=${result.reduced}")
                    }
                    publisher.schedule(epoch, result)
                }
            }
        }
        try {
            activity.window.addOnFrameMetricsAvailableListener(callback, Handler(worker.looper))
            listener = callback
            session = active
        } catch (_: RuntimeException) {
            active.set(false)
            releaseWorker()
        }
    }

    private fun stop() {
        main.removeCallbacks(reset)
        session?.set(false)
        listener?.let { runCatching { activity.window.removeOnFrameMetricsAvailableListener(it) } }
        listener = null
        session = null
    }

    private fun releaseWorker() {
        thread?.quitSafely()
        thread = null
    }

    private fun resetPolicy() {
        publisher.invalidate()
        synchronized(lock) { policy.reset() }
        reduced = false
        DrawerPerformanceTelemetry.effectsRestored()
    }

    fun dispose() { stop(); releaseWorker(); resetPolicy(); scrollers.clear() }
}

@Composable
fun rememberDrawerFrameMonitor(): DrawerFrameMonitor? {
    val activity = LocalActivity.current?.takeIf { it is DrawerFrameMonitorHost }
    val settings: PerformanceSettings = koinInject()
    val enabled by remember(settings) { settings.automaticDeviceOptimization }.collectAsStateWithLifecycle(true)
    val owner = LocalLifecycleOwner.current
    val monitor = remember(activity) { activity?.let(::DrawerFrameMonitor) }
    SideEffect { monitor?.setEnabled(enabled) }
    DisposableEffect(owner, monitor) {
        val observer = LifecycleEventObserver { _, _ ->
            monitor?.setResumed(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        owner.lifecycle.addObserver(observer)
        monitor?.setResumed(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose { owner.lifecycle.removeObserver(observer); monitor?.dispose() }
    }
    return monitor
}
