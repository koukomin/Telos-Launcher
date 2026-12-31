package de.mm20.launcher2.ui.media.video

import android.content.Context
import android.content.Intent

/** Whether videos opened from Telos play in their own process (experimental, off by default). */
object PlayerChoice {
    private const val PREFS = "video_player_options"
    private const val ISOLATED = "isolated"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isolated(context: Context): Boolean = prefs(context).getBoolean(ISOLATED, false)

    fun setIsolated(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(ISOLATED, value).apply()
    }

    fun playerIntent(context: Context): Intent =
        Intent().setClassName(context.packageName,
            if (isolated(context)) "de.mm20.launcher2.ui.media.video.IsolatedVideoPlayerActivity"
            else "de.mm20.launcher2.ui.media.video.VideoPlayerActivity")

    const val EXTRA_URIS = "de.mm20.launcher2.video.URIS"
    const val EXTRA_TITLES = "de.mm20.launcher2.video.TITLES"
    const val EXTRA_INDEX = "de.mm20.launcher2.video.INDEX"
}
