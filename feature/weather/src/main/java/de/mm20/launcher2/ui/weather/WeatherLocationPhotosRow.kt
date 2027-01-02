package de.mm20.launcher2.ui.weather

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import coil.compose.AsyncImage
import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.weather.WeatherLocationPhoto
import de.mm20.launcher2.weather.loadWeatherLocationPhotos
import kotlinx.coroutines.CancellationException
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun WeatherLocationPhotosRow(point: LatLon) {
    var open by rememberSaveable { mutableStateOf(false) }
    WeatherSection(I18nR.string.weather_nearby_photos) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Wikimedia Commons") }
    }
    if (open) {
        val result by produceState<Result<List<WeatherLocationPhoto>>?>(null, point) {
            value = null
            value = try {
                Result.success(loadWeatherLocationPhotos(point.lat, point.lon))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        TelosDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(I18nR.string.weather_nearby_photos)) },
            text = {
                val photos = result?.getOrNull()
                when {
                    result == null -> CircularProgressIndicator()
                    photos.isNullOrEmpty() -> Text(stringResource(I18nR.string.weather_no_data))
                    else -> LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(photos, key = { it.sourceUrl }) { PhotoPreview(it) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(I18nR.string.hc_close)) } },
            containerColor = virtualAppPopup(),
        )
    }
}

@Composable
private fun PhotoPreview(photo: WeatherLocationPhoto) {
    val context = LocalContext.current
    val credit = remember(photo.artist, photo.license) {
        val artist = HtmlCompat.fromHtml(photo.artist, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
        listOf(artist, photo.license).filter { it.isNotBlank() }.joinToString(" · ")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = photo.thumbnailUrl,
            contentDescription = photo.title,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.6f),
            contentScale = ContentScale.Fit,
        )
        Text(photo.title, style = MaterialTheme.typography.titleSmall)
        Text(credit, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(photo.sourceUrl)))
            }.onFailure {
                Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
            }
        }) { Text("Wikimedia Commons") }
    }
}
