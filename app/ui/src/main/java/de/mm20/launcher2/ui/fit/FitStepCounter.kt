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

    fun syncKnown(day: String, steps: Int) {
        val total = lastTotal ?: return
        if (this.day == day) baseline = total - steps.coerceAtLeast(0)
    }
}

/** Device-only counts from the app and widget never overwrite a newer value. */
internal object FitStepTotals {
    fun record(candidate: Int, read: () -> Int, write: (Int) -> Unit): Int = synchronized(this) {
        val previous = read().coerceAtLeast(0)
        val next = maxOf(previous, candidate.coerceAtLeast(0))
        if (next != previous) write(next)
        next
    }

    fun replace(value: Int, write: (Int) -> Unit) = synchronized(this) {
        write(value.coerceAtLeast(0))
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
