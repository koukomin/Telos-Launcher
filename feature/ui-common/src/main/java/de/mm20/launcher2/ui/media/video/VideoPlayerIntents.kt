package de.mm20.launcher2.ui.media.video

import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.comms.media.windowAround

fun videoFileIntent(context: Context, uri: Uri): Intent =
    PlayerChoice.playerIntent(context)
        .setData(uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

// INVARIANT: Keep the selected item and its title aligned when limiting a playlist for Binder.
fun <T> videoPlaylistIntent(
    context: Context,
    items: List<T>,
    selectedIndex: Int,
    uri: (T) -> Uri,
    title: (T) -> String,
): Intent {
    val (window, index) = items.windowAround(selectedIndex)
    return PlayerChoice.playerIntent(context)
        .putStringArrayListExtra(PlayerChoice.EXTRA_URIS, ArrayList(window.map { uri(it).toString() }))
        .putStringArrayListExtra(PlayerChoice.EXTRA_TITLES, ArrayList(window.map(title)))
        .putExtra(PlayerChoice.EXTRA_INDEX, index)
}
