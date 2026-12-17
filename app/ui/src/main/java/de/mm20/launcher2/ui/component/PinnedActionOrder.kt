package de.mm20.launcher2.ui.component

/** Preserve old pin sets and temporarily unavailable actions when ordering shortcuts. */
internal object PinnedActionOrder {
    fun resolve(pins: Set<String>, order: List<String>, available: List<String>): List<String> =
        (order + available + pins.sorted()).distinct().filter { it in pins }

    fun move(order: List<String>, available: List<String>, id: String, delta: Int): List<String> {
        val visible = order.filter { it in available }
        val position = visible.indexOf(id)
        val other = visible.getOrNull(position + delta) ?: return order
        if (position < 0) return order
        val result = order.toMutableList()
        val from = result.indexOf(id)
        val to = result.indexOf(other)
        result[from] = other
        result[to] = id
        return result
    }
}
