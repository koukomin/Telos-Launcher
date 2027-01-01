package de.mm20.launcher2.ui.store

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.media.StoreFdroidMedia
import de.mm20.launcher2.store.media.StoreFdroidMediaProvider
import de.mm20.launcher2.store.model.AppSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

private sealed interface ScreenshotState {
    data object Loading : ScreenshotState
    data object Unavailable : ScreenshotState
    data class Ready(val bitmap: ImageBitmap) : ScreenshotState
}

/** Decode the already bounded response, never a remote URL. Reduce decoded dimensions as well:
 * a tiny compressed file can otherwise allocate an unexpectedly large bitmap. */
internal fun decodeStoreScreenshot(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width !in 1..16_384 || height !in 1..16_384 || width.toLong() * height > 64_000_000L) return null
    var sample = 1
    while ((width.toLong() / sample) * (height.toLong() / sample) > 1_500_000L) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return bitmap.asImageBitmap()
}

@Composable
internal fun StoreFdroidMediaCarousel(
    source: AppSource.FDroid,
    appName: String,
    changelogCandidates: List<String>,
) {
    val provider: StoreFdroidMediaProvider = koinInject()
    val context = LocalContext.current
    val languageTag = LocalConfiguration.current.locales[0]?.toLanguageTag() ?: "en-US"
    val media by produceState(StoreFdroidMedia(), source, languageTag) {
        value = StoreFdroidMedia()
        value = provider.media(source, languageTag)
    }
    val fallback = remember(source, changelogCandidates) { provider.fallbackScreenshots(source, changelogCandidates) }
    val screenshots = media.screenshots.ifEmpty { fallback }
    if (screenshots.isEmpty() && media.videoUrl == null) return

    var opened by remember(source) { mutableStateOf<Pair<ImageBitmap, String>?>(null) }
    var videoFailed by remember(source) { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (screenshots.isNotEmpty()) {
                Text(stringResource(I18nR.string.cfit_store_screenshots), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                if (media.screenshots.isNotEmpty()) {
                    Text(stringResource(I18nR.string.store_fdroid_media_source), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    itemsIndexed(screenshots, key = { _, url -> url }) { index, url ->
                        val description = stringResource(I18nR.string.cfit_store_screenshot_desc, appName, index + 1)
                        val state by produceState<ScreenshotState>(ScreenshotState.Loading, source, url) {
                            value = ScreenshotState.Loading
                            value = try {
                                val bitmap = provider.screenshot(source, url)?.let { bytes ->
                                    withContext(Dispatchers.IO) { decodeStoreScreenshot(bytes) }
                                }
                                if (bitmap == null) ScreenshotState.Unavailable else ScreenshotState.Ready(bitmap)
                            } catch (cancelled: CancellationException) { throw cancelled }
                              catch (_: Exception) { ScreenshotState.Unavailable }
                        }
                        val ready = state as? ScreenshotState.Ready
                        val modifier = Modifier.width(168.dp).aspectRatio(9f / 16f).clip(MaterialTheme.shapes.medium)
                        Box(if (ready == null) modifier else modifier.clickable(role = Role.Button) {
                            opened = ready.bitmap to description
                        }, contentAlignment = Alignment.Center) {
                            when (val image = state) {
                                ScreenshotState.Loading -> CircularProgressIndicator()
                                ScreenshotState.Unavailable -> Text(stringResource(I18nR.string.store_fdroid_media_unavailable),
                                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                                is ScreenshotState.Ready -> Image(image.bitmap, description, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            }
                        }
                    }
                }
            }
            media.videoUrl?.let { url ->
                OutlinedButton(onClick = {
                    videoFailed = runCatching {
                        // Explicit user gesture to open a vetted published video externally.
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.isFailure
                }) {
                    Text(stringResource(I18nR.string.store_fdroid_media_video))
                }
                if (videoFailed) Text(stringResource(I18nR.string.store_fdroid_media_video_failed),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    opened?.let { (bitmap, description) ->
        Dialog(onDismissRequest = { opened = null }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(bitmap, description, Modifier.fillMaxWidth().heightIn(max = 600.dp), contentScale = ContentScale.Fit)
                    TextButton(onClick = { opened = null }) { Text(stringResource(I18nR.string.hc_close)) }
                }
            }
        }
    }
}
