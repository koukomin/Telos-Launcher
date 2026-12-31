package de.mm20.launcher2.ui.camera

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import kotlinx.serialization.Serializable

private const val EXTRA_CAMERA_GALLERY_REQUEST = "de.mm20.launcher2.camera.GALLERY_REQUEST"

@Serializable
internal data class CameraGalleryRoute(val requestId: Long) : NavKey

// INVARIANT: Each camera request opens Photos while the Viewer keeps its stable task identity.
internal fun cameraGalleryIntent(context: Context, disabledApps: Set<String>): Intent {
    if (disabledApps.any { it == "telos_viewer_app" || it == "telos_viewer_app://viewer" }) {
        return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_PHOTOS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        .putExtra(EXTRA_CAMERA_GALLERY_REQUEST, SystemClock.elapsedRealtimeNanos())
}

internal fun cameraGalleryRoute(intent: Intent): CameraGalleryRoute? =
    if (intent.hasExtra(EXTRA_CAMERA_GALLERY_REQUEST)) {
        CameraGalleryRoute(intent.getLongExtra(EXTRA_CAMERA_GALLERY_REQUEST, 0L))
    } else null
