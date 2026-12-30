package de.mm20.launcher2.ui.media

import android.app.WallpaperManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.wallpapers.WallpapersService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

// INVARIANT: local media only. Network links and private virtual filesystem paths must not be copied.
internal fun localWallpaperSource(scheme: String?) = scheme == "file" || scheme == "content"

@Composable
internal fun rememberVideoWallpaperAction(): (Uri) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val service = koinInject<WallpapersService>()
    return remember(context, scope, service) {
        { uri: Uri ->
            scope.launch {
                val opened = try {
                    localWallpaperSource(uri.scheme) && service.setVideoWallpaper(uri, false) &&
                        (context.tryStartActivity(service.getActivationIntent()) ||
                            context.tryStartActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) { false }
                if (!opened) Toast.makeText(context, I18nR.string.wallpaper_set_failure, Toast.LENGTH_LONG).show()
            }
            Unit
        }
    }
}
