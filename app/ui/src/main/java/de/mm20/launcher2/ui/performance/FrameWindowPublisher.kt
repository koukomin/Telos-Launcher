package de.mm20.launcher2.ui.performance

/** Completed windows survive scroll stop, but never a lifecycle or idle reset. */
internal class FrameWindowPublisher(
    private val post: (() -> Unit) -> Unit,
    private val publish: (ScrollFramePolicy.Window) -> Unit,
) {
    @Volatile private var generation = 0L
    fun epoch(): Long = generation
    fun invalidate() { generation++ }
    fun schedule(epoch: Long, window: ScrollFramePolicy.Window) {
        post { if (epoch == generation) publish(window) }
    }
}
