package de.mm20.launcher2.ui.settings

import android.content.res.Configuration
import de.mm20.launcher2.ui.media.MediaPip

/** Document task host: a stable data URI gives each built-in app its own Recents entry. */
class TelosAppActivity : SettingsActivity() {
    // An explicitly closed app must leave Recents. Android may still recreate an
    // unfinished task after process death, restoring its saved navigation.
    override fun finish() {
        if (isTaskRoot) finishAndRemoveTask() else super.finish()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        MediaPip.enterIfNeeded(this)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        MediaPip.inPip.value = isInPictureInPictureMode
    }
}
