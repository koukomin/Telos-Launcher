package de.mm20.launcher2.ui.media

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import de.mm20.launcher2.i18n.R as I18nR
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
    val pending = rememberSaveable { mutableStateOf<Uri?>(null) }
    fun failure() = Toast.makeText(context, I18nR.string.wallpaper_set_failure, Toast.LENGTH_LONG).show()
    DisposableEffect(service) {
        onDispose {
            if ((context as? Activity)?.isChangingConfigurations != true) {
                pending.value?.let(service::endPreview)
            }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = pending.value ?: return@rememberLauncherForActivityResult
        pending.value = null
        if (!service.endPreview(uri) || result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                if (!service.setVideoWallpaper(uri)) failure()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { failure() }
        }
    }
    return remember(context, launcher, service) {
        { uri: Uri ->
            if (localWallpaperSource(uri.scheme) && service.startPreview(uri)) {
                pending.value = uri
                try {
                    launcher.launch(service.getActivationIntent())
                } catch (_: Exception) {
                    pending.value = null
                    service.endPreview(uri)
                    failure()
                }
            } else failure()
        }
    }
}
