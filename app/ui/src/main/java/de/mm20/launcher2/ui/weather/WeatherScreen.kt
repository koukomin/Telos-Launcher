package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.preferences.MeasurementSystem
import de.mm20.launcher2.preferences.WeatherSavedLocation
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.ui.common.WeatherLocationSearchDialog
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.weather.AnimatedWeatherIcon
import de.mm20.launcher2.ui.component.weather.WeatherIcon as UIWeatherIcon
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.weather.DailyForecast
import de.mm20.launcher2.weather.Forecast
import de.mm20.launcher2.weather.SoundscapeType
import de.mm20.launcher2.weather.WeatherSoundscapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen() {
    val vm: WeatherViewModel = viewModel()
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val location by vm.location.collectAsStateWithLifecycle()
    val savedLocations by vm.savedLocations.collectAsStateWithLifecycle()
    val canRefresh by vm.canRefresh.collectAsStateWithLifecycle()
    val forecasts by vm.forecasts.collectAsStateWithLifecycle()
    val dailyForecasts by vm.dailyForecasts.collectAsStateWithLifecycle()
    val unitSystem by vm.measurementSystem.collectAsStateWithLifecycle()

    var showLocationSearch by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }

    if (showLocationSearch) {
        WeatherLocationSearchDialog(
            expanded = showLocationSearch,
            onDismissRequest = { showLocationSearch = false }
        )
    }

    if (showFontDialog) {
        de.mm20.launcher2.ui.component.PerAppFontScaleDialog(
            appKey = "weather",
            appName = stringResource(I18nR.string.widget_name_weather),
            onDismiss = { showFontDialog = false }
        )
    }


    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps = appLockVm.lockedVirtualApps.collectAsStateWithLifecycle().value ?: return
    val isLocked = lockedApps.contains("weather")
    var authGateUnlocked by de.mm20.launcher2.ui.component.rememberVirtualAppUnlocked(isLocked)

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.widget_name_weather),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
        VirtualAppWindow {

        val currentForecast = forecasts.firstOrNull()
        val locationName = currentForecast?.location?.takeIf(String::isNotBlank) ?: location?.name
        val title = locationName ?: stringResource(I18nR.string.widget_name_weather)

        Box(Modifier.fillMaxSize()) {
        de.mm20.launcher2.ui.component.weather.TelosWeatherAtmosphere(
            kind = de.mm20.launcher2.ui.component.weather.weatherAtmosphereKind(
                currentForecast?.icon,
                currentForecast?.night == true,
                currentForecast?.condition.orEmpty(),
            ),
            modifier = Modifier.fillMaxSize(),
        )
        LaunchedEffect(Unit) {
            de.mm20.launcher2.weather.WeatherSoundscapes.stop()
        }
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = {
                        TelosCyberAppBarTitle(
                            title = title,
                            statusColor = TelosCyber.NeonCyan,
                            modifier = Modifier.clickable { showLocationSearch = true },
                        )
                    },
                    navigationIcon = {
                        if (backStack.size > 1) {
                            IconButton(onClick = { backStack.removeLastOrNull() }) {
                                Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { showLocationSearch = true }) {
                            Icon(painterResource(BaseR.drawable.search_24px), contentDescription = stringResource(I18nR.string.hc_search))
                        }
                        IconButton(onClick = vm::refresh, enabled = canRefresh) {
                            Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = stringResource(I18nR.string.hc_refresh))
                        }
                        IconButton(onClick = { showFontDialog = true }) {
                            Icon(painterResource(BaseR.drawable.settings_24px), contentDescription = stringResource(I18nR.string.per_app_font_size))
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Favorite Saved Locations Chip Row
                WeatherLocationFavoritesRow(
                    currentLocationName = locationName,
                    savedLocations = savedLocations,
                    onSelectLocation = { loc ->
                        vm.setLocation(WeatherLocation.LatLon(loc.name, loc.lat, loc.lon))
                    },
                    onAddLocation = { showLocationSearch = true }
                )

                if (currentForecast == null) {
                    Text(stringResource(I18nR.string.weather_no_data))
                } else {
                    TodayHeroCard(currentForecast, forecasts, title, unitSystem)
                    WeatherMetricsGrid(currentForecast)
                }

                // Relaxing Weather Ambient Soundscapes
                WeatherSoundscapeCard()

                // Hourly Forecast Strip
                if (forecasts.isNotEmpty()) {
                    HourlyForecastCard(forecasts.take(24), unitSystem)
                }

                // Daily 14-Day Forecast Range List
                if (dailyForecasts.isNotEmpty()) {
                    DailyForecastCard(dailyForecasts.take(14), unitSystem)
                }
            }
        }
        }
    }
    }
}

@Composable
private fun WeatherLocationFavoritesRow(
    currentLocationName: String?,
    savedLocations: List<WeatherSavedLocation>,
    onSelectLocation: (WeatherSavedLocation) -> Unit,
    onAddLocation: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val defaultCities = listOf(
            WeatherSavedLocation("Αθήνα", 37.9838, 23.7275),
            WeatherSavedLocation("Ναύπλιο", 37.5673, 22.8016),
            WeatherSavedLocation("Θεσσαλονίκη", 40.6401, 22.9444),
            WeatherSavedLocation("Χανιά", 35.5138, 24.0180)
        )
        val allCities = listOf(defaultCities, savedLocations).flatten().distinctBy { it.name }

        allCities.forEach { city ->
            val selected = city.name.equals(currentLocationName, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) TelosCyber.NeonCyan.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (selected) BorderStroke(1.2.dp, TelosCyber.NeonCyan) else null,
                modifier = Modifier.clickable { onSelectLocation(city) }
            ) {
                Text(
                    text = city.name,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) TelosCyber.NeonCyan else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(30.dp).clickable { onAddLocation() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun WeatherSoundscapeCard() {
    var playingType by remember { mutableStateOf(WeatherSoundscapes.activeType) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechSurface(borderColor = TelosCyber.NeonMagenta, shape = RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TelosDotMatrixText("WEATHER SOUNDSCAPES", fontSize = 11.sp, color = TelosCyber.NeonMagenta)
                if (playingType != SoundscapeType.None) {
                    TextButton(onClick = {
                        WeatherSoundscapes.stop()
                        playingType = SoundscapeType.None
                    }) {
                        Text("Stop Audio", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SoundscapeChip("🌧️ Soft Rain", SoundscapeType.SoftRain, playingType, Modifier.weight(1f)) {
                    if (playingType == SoundscapeType.SoftRain) {
                        WeatherSoundscapes.stop()
                        playingType = SoundscapeType.None
                    } else {
                        WeatherSoundscapes.play(SoundscapeType.SoftRain)
                        playingType = SoundscapeType.SoftRain
                    }
                }

                SoundscapeChip("🌩️ Storm", SoundscapeType.Thunderstorm, playingType, Modifier.weight(1f)) {
                    if (playingType == SoundscapeType.Thunderstorm) {
                        WeatherSoundscapes.stop()
                        playingType = SoundscapeType.None
                    } else {
                        WeatherSoundscapes.play(SoundscapeType.Thunderstorm)
                        playingType = SoundscapeType.Thunderstorm
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SoundscapeChip("🌊 Waves", SoundscapeType.OceanWaves, playingType, Modifier.weight(1f)) {
                    if (playingType == SoundscapeType.OceanWaves) {
                        WeatherSoundscapes.stop()
                        playingType = SoundscapeType.None
                    } else {
                        WeatherSoundscapes.play(SoundscapeType.OceanWaves)
                        playingType = SoundscapeType.OceanWaves
                    }
                }

                SoundscapeChip("🦗 Crickets", SoundscapeType.NightCrickets, playingType, Modifier.weight(1f)) {
                    if (playingType == SoundscapeType.NightCrickets) {
                        WeatherSoundscapes.stop()
                        playingType = SoundscapeType.None
                    } else {
                        WeatherSoundscapes.play(SoundscapeType.NightCrickets)
                        playingType = SoundscapeType.NightCrickets
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundscapeChip(
    title: String,
    type: SoundscapeType,
    activeType: SoundscapeType,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val selected = activeType == type
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
        color = if (selected) TelosCyber.NeonMagenta.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.2.dp, TelosCyber.NeonMagenta) else null
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) TelosCyber.NeonMagenta else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TodayHeroCard(
    forecast: Forecast,
    allForecasts: List<Forecast>,
    locationName: String,
    unitSystem: MeasurementSystem
) {
    val isImperial = unitSystem == MeasurementSystem.UnitedStates
    val tempC = forecast.temperature - 273.15
    val tempStr = formatTemp(tempC, isImperial)

    val todayForecasts = allForecasts.take(24)
    val minC = todayForecasts.minOfOrNull { it.temperature - 273.15 } ?: tempC
    val maxC = todayForecasts.maxOfOrNull { it.temperature - 273.15 } ?: tempC
    val minMaxStr = "${formatTemp(maxC, isImperial)} / ${formatTemp(minC, isImperial)}"

    val icon = forecast.toUIWeatherIcon()
    val conditionText = forecast.condition

    val dateFormat = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val dateStr = try {
        Instant.ofEpochMilli(forecast.timestamp)
            .atZone(ZoneId.systemDefault())
            .format(dateFormat)
            .uppercase(Locale.getDefault())
    } catch (e: Exception) {
        "—"
    }

    val windLabel = stringResource(I18nR.string.weather_metric_wind)
    val precipitationLabel = stringResource(I18nR.string.weather_forecast_precipitation)
    val summaryText = listOfNotNull(
        conditionText,
        forecast.windSpeed?.let { "$windLabel: ${formatWind(it, isImperial)}" },
        forecast.precipProbability?.let { "$precipitationLabel: $it%" },
        forecast.precipitation?.let { String.format(Locale.getDefault(), "%.2f mm", it) }
    ).joinToString(" · ")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechSurface(borderColor = TelosCyber.NeonCyan, shape = RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Header Row: Big Temp + Range & Date + Icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = tempStr,
                            fontSize = 68.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 68.sp
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = minMaxStr,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Light,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }

                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TelosCyber.NeonCyan,
                        letterSpacing = 1.2.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = locationName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            painter = painterResource(BaseR.drawable.location_on_24px),
                            contentDescription = null,
                            tint = TelosCyber.NeonCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                WeatherArtwork(icon = icon, night = forecast.night, modifier = Modifier.size(84.dp))
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = conditionText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun WeatherMetricsGrid(
    forecast: Forecast,
) {
    val metrics = listOfNotNull(
        forecast.humidity?.let { Triple(I18nR.string.weather_metric_humidity_rel, "${it.roundToInt()}%", BaseR.drawable.humidity_percentage_20px) },
        forecast.uvIndex?.let { Triple(I18nR.string.weather_metric_uv, it.roundToInt().toString(), BaseR.drawable.light_mode_24px) },
        forecast.pressure?.let { Triple(I18nR.string.weather_metric_pressure, "${it.roundToInt()} hPa", BaseR.drawable.speed_24px) },
    )
    if (metrics.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(I18nR.string.weather_section_details))
        metrics.forEach { (label, value, icon) ->
            MetricTile(stringResource(label), value, icon, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    iconRes: Int,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HourlyForecastCard(
    forecasts: List<Forecast>,
    unitSystem: MeasurementSystem
) {
    val isImperial = unitSystem == MeasurementSystem.UnitedStates
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechSurface(borderColor = TelosCyber.NeonCyan, shape = RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            TelosDotMatrixText(
                stringResource(I18nR.string.weather_section_hourly),
                fontSize = 11.sp,
                color = TelosCyber.NeonCyan
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                forecasts.forEach { item ->
                    val hourText = try {
                        Instant.ofEpochMilli(item.timestamp).atZone(ZoneId.systemDefault()).format(timeFormat)
                    } catch (e: Exception) {
                        "—"
                    }
                    val itemC = item.temperature - 273.15
                    val precip = item.precipProbability ?: 0
                    val windStr = item.windSpeed?.let { formatWind(it, isImperial) } ?: "—"

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(60.dp)
                    ) {
                        Text(
                            text = formatTemp(itemC, isImperial),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (precip > 0) {
                            Text(
                                text = "$precip%",
                                style = MaterialTheme.typography.labelSmall,
                                color = TelosCyber.NeonCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Spacer(Modifier.height(14.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        WeatherArtwork(icon = item.toUIWeatherIcon(), night = item.night, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = windStr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            hourText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyForecastCard(
    dailyForecasts: List<DailyForecast>,
    unitSystem: MeasurementSystem
) {
    val isImperial = unitSystem == MeasurementSystem.UnitedStates
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE, d MMM") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechSurface(borderColor = TelosCyber.NeonGreen, shape = RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            TelosDotMatrixText(
                stringResource(I18nR.string.weather_section_daily),
                fontSize = 11.sp,
                color = TelosCyber.NeonGreen
            )
            Spacer(Modifier.height(10.dp))
            dailyForecasts.forEach { day ->
                val dayLabel = try {
                    Instant.ofEpochMilli(day.timestamp).atZone(ZoneId.systemDefault()).format(dayFormat)
                } catch (e: Exception) {
                    "Day"
                }
                val minC = day.minTemp - 273.15
                val maxC = day.maxTemp - 273.15
                val precip = day.hourlyForecasts.mapNotNull { it.precipProbability }.maxOrNull() ?: 0

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(100.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    WeatherArtwork(icon = dayToUIWeatherIcon(day.icon), night = false, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(6.dp))
                    if (precip > 0) {
                        Text(
                            text = "$precip%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelosCyber.NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(36.dp)
                        )
                    } else {
                        Spacer(Modifier.width(36.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatTemp(minC, isImperial),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    // Gradient Temperature Bar
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF3B82F6),
                                        Color(0xFFEF4444)
                                    )
                                )
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatTemp(maxC, isImperial),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun Forecast.toUIWeatherIcon(): UIWeatherIcon = dayToUIWeatherIcon(icon)

private fun dayToUIWeatherIcon(icon: Int): UIWeatherIcon = when (icon) {
    Forecast.CLEAR -> UIWeatherIcon.Clear
    Forecast.PARTLY_CLOUDY -> UIWeatherIcon.PartlyCloudy
    Forecast.OVERCAST -> UIWeatherIcon.Overcast
    Forecast.LIGHT_RAIN -> UIWeatherIcon.LightRain
    Forecast.RAIN -> UIWeatherIcon.Rain
    Forecast.HEAVY_RAIN -> UIWeatherIcon.HeavyRain
    Forecast.SNOW -> UIWeatherIcon.Snow
    Forecast.SLEET -> UIWeatherIcon.Sleet
    Forecast.HAIL -> UIWeatherIcon.Hail
    Forecast.EXTREME_COLD -> UIWeatherIcon.ExtremeCold
    Forecast.EXTREME_HEAT -> UIWeatherIcon.ExtremeHeat
    Forecast.FOG -> UIWeatherIcon.Fog
    Forecast.HAZE -> UIWeatherIcon.Haze
    Forecast.WIND -> UIWeatherIcon.Wind
    Forecast.THUNDER -> UIWeatherIcon.Thunder
    Forecast.THUNDERSTORM -> UIWeatherIcon.Thunderstorm
    else -> UIWeatherIcon.PartlyCloudy
}

private fun formatWind(metersPerSecond: Double, imperial: Boolean): String =
    if (imperial) "${(metersPerSecond * 2.23694).roundToInt()} mph"
    else "${(metersPerSecond * 3.6).roundToInt()} km/h"

private fun formatTemp(celsius: Double, imperial: Boolean): String {
    return if (imperial) {
        "${((celsius * 9 / 5) + 32).roundToInt()}°"
    } else {
        "${celsius.roundToInt()}°"
    }
}
