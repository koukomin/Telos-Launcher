package de.mm20.launcher2.ui.media.photos

import java.util.UUID

/** Keep one gallery selection in-process; never send a large album through Binder. */
internal object PhotoViewerSession {
    const val EXTRA = "de.mm20.launcher2.photos.SESSION"
    data class Selection(val items: List<PhotoItem>, val start: Int)
    private var pending: Pair<String, Selection>? = null

    fun store(items: List<PhotoItem>, start: Int): String = UUID.randomUUID().toString().also {
        pending = it to Selection(items, start)
    }

    fun take(token: String?): Selection? {
        val entry = pending?.takeIf { it.first == token } ?: return null
        pending = null
        return entry.second
    }
}
