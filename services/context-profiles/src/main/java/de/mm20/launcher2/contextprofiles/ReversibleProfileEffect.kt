package de.mm20.launcher2.contextprofiles

/** Restore the original value only while the profile still owns the live value. */
internal class ReversibleProfileEffect<T : Any>(
    private val read: suspend () -> T?,
    private val write: suspend (T) -> Boolean,
) {
    private var baseline: T? = null
    private var applied: T? = null

    suspend fun apply(target: T?) {
        if (target == null && applied == null) return
        val current = read() ?: return
        val lastApplied = applied
        if (current != lastApplied) {
            applied = null
            baseline = null
        }
        if (target == null) {
            val original = baseline ?: return
            if (write(original)) {
                baseline = null
                applied = null
            }
        } else if (target != current && write(target)) {
            if (baseline == null) baseline = current
            applied = target
        }
    }
}
