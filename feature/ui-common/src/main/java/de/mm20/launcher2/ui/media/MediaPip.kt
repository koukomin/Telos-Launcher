package de.mm20.launcher2.ui.media

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.staticCompositionLocalOf
import de.mm20.launcher2.comms.media.video.VideoPrefs
import kotlinx.coroutines.flow.MutableStateFlow

enum class MediaPipApp(val prefKey: String) {
    Video(VideoPrefs.PIP_VIDEO),
    Tv(VideoPrefs.PIP_TV),
    Youtube(VideoPrefs.PIP_YOUTUBE),
    Stremio(VideoPrefs.PIP_STREMIO),
}

/** When video/TV/YouTube/Stremio is playing, leaving can open a system mini window per app setting. */
object MediaPip {
    val inPip = MutableStateFlow(false)
    @Volatile var source: MediaPipApp? = null

    fun setPlaying(app: MediaPipApp, playing: Boolean) {
        source = if (playing) app else if (source == app) null else source
    }

    fun enterIfNeeded(activity: Activity) {
        if (Build.VERSION.SDK_INT < 26) return
        val app = source ?: return
        if (!VideoPrefs.pipOnLeave(activity, app.prefKey)) return
        if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (activity.isInPictureInPictureMode) return
        runCatching {
            activity.enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
            )
        }
    }
}

val LocalMediaPip = staticCompositionLocalOf { false }
