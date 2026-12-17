package de.mm20.launcher2.ui.media.video

import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.comms.media.windowAround

internal fun videoFileIntent(context: Context, uri: Uri): Intent =
    Intent(context, PlayerChoice.playerClass(context))
        .setData(uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

// INVARIANT: Keep the selected item and its title aligned when limiting a playlist for Binder.
internal fun <T> videoPlaylistIntent(
    context: Context,
    items: List<T>,
    selectedIndex: Int,
    uri: (T) -> Uri,
    title: (T) -> String,
): Intent {
    val (window, index) = items.windowAround(selectedIndex)
    return Intent(context, PlayerChoice.playerClass(context))
        .putStringArrayListExtra(VideoPlayerActivity.EXTRA_URIS, ArrayList(window.map { uri(it).toString() }))
        .putStringArrayListExtra(VideoPlayerActivity.EXTRA_TITLES, ArrayList(window.map(title)))
        .putExtra(VideoPlayerActivity.EXTRA_INDEX, index)
}
