package de.mm20.launcher2.ui.weather

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.weather.NationalWeatherAdvisory
import de.mm20.launcher2.weather.loadNationalWeatherAdvisories
import kotlinx.coroutines.CancellationException
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun WeatherAdvisoriesSection(point: LatLon?) {
    var showAdvisories by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    WeatherSection(I18nR.string.weather_alert_channel) {
        WeatherStormTracks()
        if (point != null) {
            OutlinedButton(
                onClick = { showAdvisories = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(I18nR.string.all2_weather_noaa_nws)) }
        }
        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.nhc.noaa.gov/")))
                }.onFailure {
                    Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(I18nR.string.all2_weather_noaa_nhc)) }
    }
    if (showAdvisories && point != null) {
        key(point) {
            var attempt by rememberSaveable { mutableIntStateOf(0) }
            val advisories by produceState<Result<List<NationalWeatherAdvisory>>?>(null, attempt) {
                value = try {
                    Result.success(loadNationalWeatherAdvisories(point.lat, point.lon))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            TelosDialog(
                onDismissRequest = { showAdvisories = false },
                title = { Text(stringResource(I18nR.string.all2_weather_nws_title)) },
                text = {
                    val result = advisories
                    val alerts = result?.getOrNull()
                    when {
                        result == null -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                            Text(stringResource(I18nR.string.all2_loading))
                        }
                        alerts == null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(I18nR.string.all2_weather_advisories_failed),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            OutlinedButton(onClick = { attempt++ }) {
                                Text(stringResource(I18nR.string.all2_retry))
                            }
                        }
                        alerts.isEmpty() -> Text(stringResource(I18nR.string.weather_dashboard_no_advisories))
                        else -> LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            itemsIndexed(alerts, key = { index, alert -> "$index-${alert.event}" }) { _, alert ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(alert.event, style = MaterialTheme.typography.titleMedium)
                                    alert.headline?.let { Text(it) }
                                    alert.description?.let { Text(it) }
                                    alert.instruction?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAdvisories = false }) { Text(stringResource(I18nR.string.hc_close)) }
                },
                containerColor = virtualAppPopup(),
            )
        }
    }
}
