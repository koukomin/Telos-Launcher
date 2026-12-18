package de.mm20.launcher2.ui.weather

import android.content.Intent
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.ui.component.TelosCyberIcon
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import kotlin.math.roundToInt

private enum class WeatherLayer(val overlay: String, val label: Int? = null) {
    Radar("radar", I18nR.string.weather_dashboard_radar),
    Rain("rain", I18nR.string.weather_forecast_precipitation),
    Wind("wind", I18nR.string.weather_metric_wind),
    Temperature("temp", I18nR.string.dimension_temperature),
    Clouds("clouds", I18nR.string.weather_condition_cloudy),
    Humidity("rh", I18nR.string.weather_metric_humidity),
    Pressure("pressure", I18nR.string.weather_metric_pressure),
    DewPoint("dewpoint", I18nR.string.weather_dashboard_dew),
    Visibility("visibility", I18nR.string.weather_metric_visibility),
    Ultraviolet("uvindex", I18nR.string.weather_metric_uv),
    FineParticulates("pm2p5"),
}

private const val EMBED_HOST = "embed.windy.com"
private const val EMBED_PATH = "/embed2.html"

@Composable
internal fun WeatherRadarDialog(coordinates: LatLon?, onDismiss: () -> Unit) {
    var active by rememberSaveable { mutableStateOf(WeatherLayer.Radar) }
    var play by rememberSaveable { mutableStateOf(false) }
    var offsetHours by rememberSaveable { mutableStateOf(0) }
    val context = LocalContext.current
    val error = stringResource(I18nR.string.weather_no_data)
    // The map needs a city centre; do not send fine device coordinates to a second provider.
    val lat = coordinates?.let { (it.lat * 100).roundToInt() / 100.0 } ?: 0.0
    val lon = coordinates?.let { (it.lon * 100).roundToInt() / 100.0 } ?: 0.0
    val zoom = if (coordinates == null) 2 else 7
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(8.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        TelosCyberIcon(
                            painterResource(BaseR.drawable.close_24px),
                            stringResource(I18nR.string.hc_close),
                            isSelected = false,
                        )
                    }
                    Text("Windy", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        val uri = Uri.parse("https://www.windy.com/${active.overlay}?$lat,$lon,$zoom")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            .onFailure { Toast.makeText(context, error, Toast.LENGTH_SHORT).show() }
                    }) {
                        Text(stringResource(I18nR.string.weather_dashboard_radar_open))
                    }
                }
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WeatherLayer.entries) { layer ->
                        FilterChip(selected = active == layer, onClick = { active = layer }, label = {
                            Text(layer.label?.let { stringResource(it) } ?: "PM₂.₅")
                        })
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    key(active, lat, lon, zoom, play, offsetHours) {
                        val calendar = if (active == WeatherLayer.Radar || offsetHours == 0) "now" else offsetHours.toString()
                        val url = "https://$EMBED_HOST$EMBED_PATH?lat=$lat&lon=$lon&zoom=$zoom" +
                            "&overlay=${active.overlay}&level=surface&calendar=$calendar&type=map&radarRange=-1&play=$play&marker=${coordinates != null}"
                        WindyMap(url)
                    }
                }
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = play, onClick = { play = !play; offsetHours = 0 },
                            label = { Text(stringResource(I18nR.string.hc_play)) })
                    }
                    if (active != WeatherLayer.Radar) {
                        items(listOf(0, 12, 24)) { hours ->
                            FilterChip(selected = !play && offsetHours == hours,
                                onClick = { offsetHours = hours; play = false },
                                label = { Text(if (hours == 0) "0 h" else "+$hours h") })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WindyMap(url: String) {
    var failed by remember { mutableStateOf(false) }
    if (failed) {
        Text(stringResource(I18nR.string.weather_no_data), modifier = Modifier.padding(16.dp))
    } else {
        AndroidView(
            factory = { context ->
                runCatching { createWindyView(context, url) { failed = true } }.getOrElse {
                    failed = true
                    android.view.View(context)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onReset = null,
            onRelease = { if (it is WebView) it.destroy() },
        )
    }
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
private fun createWindyView(context: android.content.Context, url: String, onFailure: () -> Unit): WebView =
    WebView(context).apply {
        settings.javaScriptEnabled = true // Required by the official map; no native JavaScript bridge.
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val destination = request.url
                return destination.scheme != "https" ||
                    (request.isForMainFrame && (destination.host != EMBED_HOST || destination.path != EMBED_PATH))
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) onFailure()
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame) onFailure()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                onFailure()
                return true
            }
        }
        loadUrl(url)
    }
