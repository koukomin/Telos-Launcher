package de.mm20.launcher2.ui.fit

/** Serialize app and widget updates to the same stored daily total. */
internal object FitWaterCounter {
    fun adjust(delta: Int, read: () -> Int, write: (Int) -> Unit): Int = synchronized(this) {
        val next = (read().coerceAtLeast(0).toLong() + delta.toLong())
            .coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        write(next)
        next
    }

    fun set(value: Int, write: (Int) -> Unit): Int = synchronized(this) {
        val next = value.coerceAtLeast(0)
        write(next)
        next
    }
}
