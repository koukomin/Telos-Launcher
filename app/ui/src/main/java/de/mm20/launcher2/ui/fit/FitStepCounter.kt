package de.mm20.launcher2.ui.fit

/** Converts the cumulative device counter into a daily count using the first available sample. */
internal class FitStepCounter {
    private var day: String? = null
    private var baseline: Float? = null
    private var lastTotal: Float? = null

    fun count(day: String, total: Float, knownSteps: Int): Int {
        val known = knownSteps.coerceAtLeast(0)
        if (this.day != day) {
            this.day = day
            baseline = null
            lastTotal = null
        }
        if (!total.isFinite() || total < 0f) return known
        if (baseline == null || (lastTotal != null && total < lastTotal!!)) baseline = total - known
        lastTotal = total
        return (total - baseline!!).toInt().coerceAtLeast(0)
    }
}

internal data class FitStepSample(
    val steps: Int,
    val kind: Int = 0,
    val sensorTotal: Float? = null,
    val timestampNanos: Long = 0,
    val bootCount: Int = -1,
    val installationId: String = "",
    val sessionId: String = "",
    val activeDay: String = "",
    val activeTimestampNanos: Long = 0,
    val activeBootCount: Int = -1,
    val activeInstallationId: String = "",
    val activeSessionId: String = "",
)

internal data class FitDailySteps(val day: String, val steps: Int)

internal fun fitWidgetSteps(today: String, observed: FitDailySteps, local: Int): Int =
    maxOf(0, local, if (observed.day == today) observed.steps else 0)

/** Serialize sensor samples from Fit and the widget, including their sensor timestamps. */
internal object FitStepTotals {
    private const val COUNTER = 1
    private const val DETECTOR = 2

    fun counter(
        day: String, total: Float, timestamp: Long, elapsed: Long, boot: Int, installation: String, session: String,
        read: () -> FitStepSample, write: (FitStepSample) -> Unit,
    ): FitStepSample = synchronized(this) {
        val previous = read()
        if (!total.isFinite() || total < 0f || timestamp <= 0 || timestamp > elapsed) return@synchronized previous
        if (isStale(previous, timestamp, elapsed, boot, installation, session)) return@synchronized previous
        val previousTotal = previous.sensorTotal
        val compatible = previous.activeDay == day && sameBoot(
            previous.timestampNanos, previous.bootCount, previous.installationId, previous.sessionId,
            elapsed, boot, installation, session,
        ) && previous.kind == COUNTER && previousTotal != null
        if (compatible && timestamp <= previous.timestampNanos) return@synchronized previous
        val delta = if (compatible && previousTotal != null && total >= previousTotal) {
            (total - previousTotal).toLong().coerceAtMost(Int.MAX_VALUE.toLong())
        } else 0L
        val next = FitStepSample(
            steps = (previous.steps.coerceAtLeast(0).toLong() + delta).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            kind = COUNTER, sensorTotal = total, timestampNanos = timestamp, bootCount = boot,
            installationId = installation, sessionId = session, activeDay = day, activeTimestampNanos = timestamp,
            activeBootCount = boot, activeInstallationId = installation, activeSessionId = session,
        )
        write(next)
        next
    }

    fun detector(
        day: String, timestamp: Long, elapsed: Long, boot: Int, installation: String, session: String,
        read: () -> FitStepSample, write: (FitStepSample) -> Unit,
    ): FitStepSample = synchronized(this) {
        val previous = read()
        if (timestamp <= 0 || timestamp > elapsed) return@synchronized previous
        if (isStale(previous, timestamp, elapsed, boot, installation, session)) return@synchronized previous
        val next = FitStepSample(
            steps = (previous.steps.coerceAtLeast(0).toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            kind = DETECTOR, timestampNanos = timestamp, bootCount = boot, installationId = installation,
            sessionId = session, activeDay = day, activeTimestampNanos = timestamp, activeBootCount = boot,
            activeInstallationId = installation, activeSessionId = session,
        )
        write(next)
        next
    }

    private fun isStale(previous: FitStepSample, timestamp: Long, elapsed: Long, boot: Int,
        installation: String, session: String): Boolean =
        previous.activeDay.isNotEmpty() && sameBoot(
            previous.activeTimestampNanos, previous.activeBootCount, previous.activeInstallationId,
            previous.activeSessionId, elapsed, boot, installation, session,
        ) && timestamp <= previous.activeTimestampNanos

    private fun sameBoot(previousTimestamp: Long, previousBoot: Int, previousInstallation: String,
        previousSession: String, elapsed: Long, boot: Int, installation: String, session: String): Boolean {
        if (previousTimestamp > elapsed || previousInstallation.isEmpty() || previousInstallation != installation) return false
        return if (previousBoot >= 0 && boot >= 0) previousBoot == boot
        else previousSession.isNotEmpty() && previousSession == session
    }

    fun replace(value: Int, write: (Int) -> Unit) = synchronized(this) {
        write(value.coerceAtLeast(0))
    }
}

/** Overlay Health Connect on device-only steps without storing the health total as sensor data. */
internal class FitStepDisplay {
    private var day: String? = null
    private var anchorDevice = 0
    private var anchorDisplayed = 0

    fun observe(day: String, device: Int, visible: Int): Int {
        val currentDevice = device.coerceAtLeast(0)
        if (this.day != day) {
            this.day = day
            anchorDevice = currentDevice
            anchorDisplayed = maxOf(visible, currentDevice)
        }
        val delta = (currentDevice - anchorDevice).coerceAtLeast(0)
        val projected = (anchorDisplayed.toLong() + delta).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return maxOf(visible, currentDevice, projected)
    }

    fun syncHealth(day: String, device: Int, visible: Int, health: Int): Int {
        val current = observe(day, device, visible)
        if (health > current) {
            anchorDevice = device.coerceAtLeast(0)
            anchorDisplayed = health
            return health
        }
        return current
    }
}

/** Reject a response from an older refresh or from a different local day. */
internal class FitHealthRequestGate {
    data class Request(val generation: Long, val day: String)
    private var generation = 0L

    fun begin(day: String): Request = Request(++generation, day)
    fun accepts(request: Request, today: String): Boolean =
        request.generation == generation && request.day == today
}
