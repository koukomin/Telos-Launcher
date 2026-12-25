package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import de.mm20.launcher2.ui.common.share.ShareActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.preferences.MeasurementSystem
import de.mm20.launcher2.preferences.WeatherSavedLocation
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.ui.common.WeatherLocationSearchDialog
import de.mm20.launcher2.ui.component.TelosCyberIcon
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.settings.weather.WeatherIntegrationSettingsRoute
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.component.weather.WeatherIcon as UIWeatherIcon
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.weather.DailyForecast
import de.mm20.launcher2.weather.Forecast
import de.mm20.launcher2.weather.SoundscapeType
import de.mm20.launcher2.weather.WeatherSoundscapes
import de.mm20.launcher2.weather.openmeteo.WeatherDashboardData
import de.mm20.launcher2.weather.openmeteo.loadWeatherDashboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(startWithRadar: Boolean = false) {
    val vm: WeatherViewModel = viewModel()
    val context = LocalContext.current
    val flatIcons by vm.flatIcons.collectAsStateWithLifecycle(false)
    val backStack = LocalBackStack.current
    val location by vm.location.collectAsStateWithLifecycle()
    val savedLocations by vm.savedLocations.collectAsStateWithLifecycle()
    val canRefresh by vm.canRefresh.collectAsStateWithLifecycle()
    val forecasts by vm.forecasts.collectAsStateWithLifecycle()
    val storedDaily by vm.dailyForecasts.collectAsStateWithLifecycle()
    val alertConfig by vm.alertConfig.collectAsStateWithLifecycle(initialValue = null)
    val unitSystem by vm.measurementSystem.collectAsStateWithLifecycle()
    val dashboardLocation by vm.dashboardLocation.collectAsStateWithLifecycle()

    var showLocationSearch by rememberSaveable { mutableStateOf(false) }
    var showCities by rememberSaveable { mutableStateOf(false) }
    var showDaily by rememberSaveable { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRadar by rememberSaveable(startWithRadar) { mutableStateOf(startWithRadar) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDayLocation by rememberSaveable { mutableStateOf<String?>(null) }
    var showHourlyDetails by rememberSaveable { mutableStateOf(false) }
    var selectedHour by rememberSaveable { mutableStateOf<Long?>(null) }
    var showTrends by rememberSaveable { mutableStateOf(false) }
    var refreshDetails by remember { mutableIntStateOf(0) }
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
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("weather")
    var authGateUnlocked by remember { mutableStateOf(false) }

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.widget_name_weather),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
        WeatherWindow(flatIcons) {
            val currentForecast = forecasts.firstOrNull()
            val locationName = currentForecast?.location?.takeIf(String::isNotBlank) ?: location?.name
            val title = locationName ?: stringResource(I18nR.string.widget_name_weather)
            val isImperial = unitSystem == MeasurementSystem.UnitedStates
            val scope = rememberCoroutineScope()
            var photoRevision by remember { mutableIntStateOf(0) }
            var hasPhoto by remember { mutableStateOf(false) }
            var editingPhoto by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { hasPhoto = hasWeatherPhoto(context) }
            val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) {
                    scope.launch {
                        editingPhoto = true
                        try {
                            storeWeatherPhoto(context, uri)
                            hasPhoto = true
                            photoRevision++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
                        } finally {
                            editingPhoto = false
                        }
                    }
                }
            }
            val dailyForecasts = remember(currentForecast, storedDaily) {
                storedDaily.takeIf { all ->
                    val first = all.firstOrNull()?.hourlyForecasts?.firstOrNull()
                    first?.updateTime == currentForecast?.updateTime && first?.location == currentForecast?.location
                }?.let { dailyForecastWindow(it, currentForecast?.timestamp, ZoneId.systemDefault()) }.orEmpty()
            }
            val alerts = remember(dailyForecasts, alertConfig) {
                alertConfig?.let { config ->
                    de.mm20.launcher2.weather.WeatherAlertEvaluator.evaluate(
                        dailyForecasts.flatMap { it.hourlyForecasts }, config, System.currentTimeMillis()
                    )
                }.orEmpty()
            }
            val target = dashboardLocation?.takeIf { it.forecast == currentForecast }
            if (showRadar) WeatherRadarDialog(target?.coordinates) { showRadar = false }
            val supplementalPoint = target?.takeIf { it.openMeteo }?.coordinates
            val extra = key(supplementalPoint) {
                val data by produceState<WeatherDashboardData?>(null, refreshDetails) {
                    if (supplementalPoint != null) {
                        value = withContext(Dispatchers.IO) {
                            loadWeatherDashboard(supplementalPoint.lat, supplementalPoint.lon)
                        }
                    }
                }
                data
            }
            val day = remember(dailyForecasts, selectedDay, selectedDayLocation, locationName) {
                dailyForecasts.firstOrNull { it.timestamp == selectedDay && selectedDayLocation == locationName }
            }
            if (showCities) {
                WeatherCities(savedLocations, locationName, currentForecast, isImperial,
                    onSelect = {
                        vm.setLocation(WeatherLocation.LatLon(it.name, it.lat, it.lon))
                        showCities = false
                    },
                    onAdd = { showCities = false; showLocationSearch = true },
                    onRename = vm::renameSavedLocation, onRemove = vm::removeSavedLocation,
                    onDismiss = { showCities = false },
                )
            }
            if (showDaily) {
                DailyOverview(dailyForecasts.take(8), isImperial, { showDaily = false }) {
                    selectedDayLocation = locationName
                    selectedDay = it
                }
            }
            if (showHourlyDetails) {
                ForecastDetailsDialog(
                    stringResource(I18nR.string.weather_section_hourly), forecasts, isImperial,
                    initialHour = selectedHour,
                ) {
                    showHourlyDetails = false
                    selectedHour = null
                }
            }
            if (day != null) {
                ForecastDetailsDialog(weatherDate(day.timestamp, "EEEE, d MMM"), day.hourlyForecasts, isImperial) {
                    selectedDay = null
                }
            }

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val artworkMaxHeight = weatherArtworkMaxHeight(maxHeight.value, androidx.compose.ui.platform.LocalDensity.current.fontScale).dp
                var soundscape by remember { mutableStateOf(SoundscapeType.None) }
                LaunchedEffect(Unit) { WeatherSoundscapes.stop() }
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                            title = {
                                val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
                                Text(currentForecast?.let { weatherDate(it.updateTime, pattern) }
                                    ?: stringResource(I18nR.string.widget_name_weather), maxLines = 1)
                            },
                            navigationIcon = {
                                val canShowBack = de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton()
                                val navigateBack = de.mm20.launcher2.ui.component.scaffold.rememberTelosNavigateBack()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (canShowBack) {
                                        WeatherAction(BaseR.drawable.arrow_back_24px, I18nR.string.hc_back) {
                                            navigateBack()
                                        }
                                    }
                                    WeatherAction(BaseR.drawable.menu_24px, I18nR.string.hc_menu) { showCities = true }
                                }
                            },
                            actions = {
                                WeatherAction(BaseR.drawable.search_24px, I18nR.string.hc_search) {
                                    showLocationSearch = true
                                }
                                WeatherAction(BaseR.drawable.share_24px, I18nR.string.search_action_share, currentForecast != null) {
                                    if (currentForecast != null) {
                                        val degrees = if (isImperial) "F" else "C"
                                        val temp = formatTemp(currentForecast.temperature - 273.15, isImperial)
                                        runCatching {
                                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "$title · $temp$degrees · ${currentForecast.condition}")
                                            }, null))
                                        }.onFailure {
                                            Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                Box {
                                    WeatherAction(BaseR.drawable.settings_24px, I18nR.string.hc_settings) {
                                        showSettings = true
                                    }
                                    DropdownMenu(
                                        expanded = showSettings,
                                        onDismissRequest = { showSettings = false },
                                        containerColor = virtualAppPopup(),
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.hc_refresh)) },
                                            enabled = canRefresh,
                                            onClick = {
                                                showSettings = false
                                                vm.refresh()
                                                refreshDetails++
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.preference_weather_provider)) },
                                            onClick = {
                                                showSettings = false
                                                backStack.add(WeatherIntegrationSettingsRoute)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.desktop_mode_wallpaper_choose_image)) },
                                            enabled = !editingPhoto,
                                            onClick = {
                                                showSettings = false
                                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                        )
                                        if (hasPhoto) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(I18nR.string.intruder_photo_delete)) },
                                                enabled = !editingPhoto,
                                                onClick = {
                                                    showSettings = false
                                                    scope.launch {
                                                        clearWeatherPhoto(context)
                                                        hasPhoto = false
                                                    }
                                                },
                                            )
                                            if (!isLocked && currentForecast != null) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(I18nR.string.notes_share_image)) },
                                                    enabled = !editingPhoto,
                                                    onClick = {
                                                        showSettings = false
                                                        val temp = formatTemp(currentForecast.temperature - 273.15, isImperial)
                                                        val unit = if (isImperial) "F" else "C"
                                                        scope.launch {
                                                            val shared = withContext(Dispatchers.IO) {
                                                                ShareActions.shareFile(
                                                                    context, weatherPhotoFile(context),
                                                                    mime = "image/jpeg",
                                                                    text = "$title · $temp$unit · ${currentForecast.condition}",
                                                                )
                                                            }
                                                            if (!shared) Toast.makeText(
                                                                context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.weather_flat_icons)) },
                                            trailingIcon = { Checkbox(checked = flatIcons, onCheckedChange = null) },
                                            onClick = { vm.setFlatIcons(!flatIcons) },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.per_app_font_size)) },
                                            onClick = { showSettings = false; showFontDialog = true },
                                        )
                                    }
                                }
                            },
                        )
                    },
                ) { padding ->
                    var isRefreshing by remember { mutableStateOf(false) }
                    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = {
                            if (canRefresh) {
                                isRefreshing = true
                                vm.refresh()
                                refreshDetails++
                                scope.launch {
                                    kotlinx.coroutines.delay(900)
                                    isRefreshing = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                    ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (currentForecast == null) {
                            item("empty") { Text(stringResource(I18nR.string.weather_no_data)) }
                        } else {
                            item("current") {
                                val fixed = (location as? WeatherLocation.LatLon)
                                    ?.takeIf { it.name == locationName }
                                val saved = fixed != null && savedLocations.any { it.name == fixed.name }
                                CurrentWeatherCard(
                                    currentForecast, dailyForecasts.firstOrNull(), title, isImperial,
                                    photoRevision.takeIf { hasPhoto }, artworkMaxHeight,
                                ) {
                                    if (fixed != null) {
                                        val label = stringResource(if (saved) I18nR.string.hc_remove else I18nR.string.hc_add_to_favorites)
                                        IconToggleButton(checked = saved, onCheckedChange = { add ->
                                            if (add) vm.addSavedLocation(fixed.name, fixed.lat, fixed.lon)
                                            else vm.removeSavedLocation(fixed.name)
                                        }) {
                                            TelosCyberIcon(
                                                painterResource(if (saved) BaseR.drawable.star_24px_filled else BaseR.drawable.star_24px_outlined),
                                                label, saved, accentColor = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                            item("today-strip") {
                                TodayWeatherQuickStrip(
                                    forecast = currentForecast,
                                    today = dailyForecasts.firstOrNull(),
                                    extra = extra,
                                    isImperial = isImperial,
                                )
                            }
                            if (alerts.isNotEmpty()) {
                                item("alerts") { ForecastAlertsSection(alerts) }
                            }
                            item("today-advice") {
                                TodayWeatherAdviceCard(
                                    forecast = currentForecast,
                                    extra = extra,
                                )
                            }
                            item("details") { WeatherMetricsGrid(currentForecast, extra?.conditions, isImperial) }
                            item("hourly") {
                                WeatherSection(I18nR.string.weather_section_hourly) {
                                    val hourly = remember(forecasts) { forecasts.take(24) }
                                    HourlyForecastStrip(hourly, isImperial) { hour ->
                                        selectedHour = hour
                                        showHourlyDetails = true
                                    }
                                    TextButton(onClick = {
                                        selectedHour = null
                                        showHourlyDetails = true
                                    }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text(stringResource(I18nR.string.hc_details))
                                    }
                                }
                            }
                            if (dailyForecasts.isNotEmpty()) {
                                item("daily") {
                                    DailyForecastCard(dailyForecasts, isImperial, onOverview = { showDaily = true }) {
                                        selectedDayLocation = locationName
                                        selectedDay = it
                                    }
                                }
                            }
                            item("precipitation") { PrecipitationChart(forecasts) }
                            item("trends") {
                                TextButton(onClick = { showTrends = !showTrends }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(if (showTrends) I18nR.string.hc_close else I18nR.string.weather_forecast_charts))
                                }
                                if (showTrends) WeatherTrendCharts(forecasts, isImperial)
                            }
                            if (extra != null) {
                                item("next-hour") { NextHourPrecipitation(extra.nextHour, isImperial) }
                                item("air") { extra.air?.let { AirQualitySection(it) } }
                                item("sky") { extra.sky?.let { SkySection(it) } }
                            }
                            item("wind") { WindSection(currentForecast, extra?.conditions, isImperial) }
                            item("radar") {
                                WeatherSection(I18nR.string.weather_dashboard_radar) {
                                    OutlinedButton(
                                        onClick = { showRadar = true },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Icon(painterResource(BaseR.drawable.public_24px), contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(I18nR.string.hc_open))
                                    }
                                }
                            }
                            item("official-advisories") { WeatherAdvisoriesSection(target?.coordinates) }
                            target?.coordinates?.let { point -> item("location-photos") { WeatherLocationPhotosRow(point) } }
                            item("source") {
                                Text(currentForecast.provider, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        item("soundscapes") {
                            WeatherSoundscapeCard(soundscape) { choice ->
                                if (choice == SoundscapeType.None || choice == soundscape) {
                                    WeatherSoundscapes.stop()
                                    soundscape = SoundscapeType.None
                                } else {
                                    WeatherSoundscapes.play(choice)
                                    soundscape = choice
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherWindow(flatIcons: Boolean, content: @Composable () -> Unit) {
    VirtualAppWindow {
        val palette = MaterialTheme.colorScheme
        val colors = if (palette.background.luminance() < 0.5f) {
            palette.copy(background = Color.Black, surfaceContainer = Color(0xFF141414), primary = Color(0xFF54A4FF))
        } else palette
        MaterialTheme(colorScheme = colors) {
            CompositionLocalProvider(LocalFlatWeatherIcons provides flatIcons, content = content)
        }
    }
}

@Composable
private fun WeatherAction(icon: Int, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        if (enabled) {
            TelosCyberIcon(painterResource(icon), stringResource(label), isSelected = false)
        } else {
            Icon(painterResource(icon), stringResource(label))
        }
    }
}

@Composable
private fun WeatherCities(
    saved: List<WeatherSavedLocation>,
    current: String?,
    forecast: Forecast?,
    imperial: Boolean,
    onSelect: (WeatherSavedLocation) -> Unit,
    onAdd: () -> Unit,
    onRename: (WeatherSavedLocation, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<WeatherSavedLocation?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(onClick = onDismiss)) {
            Surface(Modifier.fillMaxHeight().fillMaxWidth(.8f), color = MaterialTheme.colorScheme.surfaceContainer) {
                LazyColumn(Modifier.safeDrawingPadding(), contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            WeatherAction(BaseR.drawable.arrow_back_24px, I18nR.string.hc_back, onClick = onDismiss)
                            WeatherAction(BaseR.drawable.add_24px, I18nR.string.weather_widget_set_location, onClick = onAdd)
                        }
                    }
                    items((saved + suggestedCities).distinctBy { it.name }, key = { it.name }) { city ->
                        var menu by remember { mutableStateOf(false) }
                        Surface(onClick = { onSelect(city) }, shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(city.name, style = MaterialTheme.typography.titleLarge)
                                    if (forecast != null && current == city.name) {
                                        Text(formatTemp(forecast.temperature - 273.15, imperial),
                                            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Thin)
                                        WeatherArtwork(forecast.toUIWeatherIcon(), forecast.night, Modifier.size(40.dp), forecast.condition)
                                    }
                                }
                                if (city in saved) Box {
                                    WeatherAction(BaseR.drawable.more_vert_24px, I18nR.string.hc_more) { menu = true }
                                    TelosDropdownMenu(menu, { menu = false }) {
                                        DropdownMenuItem({ Text(stringResource(I18nR.string.hc_rename)) },
                                            { menu = false; editing = city })
                                        DropdownMenuItem({ Text(stringResource(I18nR.string.hc_remove)) },
                                            { menu = false; onRemove(city.name) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        editing?.let { city ->
            var name by remember(city) { mutableStateOf(city.name) }
            AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { editing = null },
                text = { OutlinedTextField(name, { name = it }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.hc_rename)) }) },
                confirmButton = {
                    TextButton(enabled = name.isNotBlank() && saved.none { it.name == name.trim() },
                        onClick = { onRename(city, name.trim()); editing = null }) {
                        Text(stringResource(I18nR.string.hc_save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editing = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
                })
        }
    }
}

private val suggestedCities = listOf(
    WeatherSavedLocation("Αθήνα", 37.9838, 23.7275),
    WeatherSavedLocation("Ναύπλιο", 37.5673, 22.8016),
    WeatherSavedLocation("Θεσσαλονίκη", 40.6401, 22.9444),
    WeatherSavedLocation("Χανιά", 35.5138, 24.0180),
)

@Composable
private fun WeatherSoundscapeCard(playingType: SoundscapeType, select: (SoundscapeType) -> Unit) {
    WeatherSection(I18nR.string.weather_section_soundscapes) {
        if (playingType != SoundscapeType.None) {
            TextButton(onClick = { select(SoundscapeType.None) }) {
                Text(stringResource(I18nR.string.hc_stop))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundscapeChip(stringResource(I18nR.string.weather_sound_soft_rain), SoundscapeType.SoftRain, playingType, Modifier.weight(1f)) {
                select(SoundscapeType.SoftRain)
            }
            SoundscapeChip(stringResource(I18nR.string.weather_condition_thunderstorm), SoundscapeType.Thunderstorm, playingType, Modifier.weight(1f)) {
                select(SoundscapeType.Thunderstorm)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundscapeChip(stringResource(I18nR.string.weather_sound_waves), SoundscapeType.OceanWaves, playingType, Modifier.weight(1f)) {
                select(SoundscapeType.OceanWaves)
            }
            SoundscapeChip(stringResource(I18nR.string.weather_sound_crickets), SoundscapeType.NightCrickets, playingType, Modifier.weight(1f)) {
                select(SoundscapeType.NightCrickets)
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
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick() },
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

internal fun weatherArtworkMaxHeight(availableHeightDp: Float, fontScale: Float): Float =
    (availableHeightDp * if (fontScale >= 1.3f) 0.30f else 0.40f).coerceIn(96f, 280f)

@Composable
internal fun CurrentWeatherCard(
    forecast: Forecast,
    day: DailyForecast?,
    locationName: String,
    imperial: Boolean,
    photoRevision: Int?,
    artworkMaxHeight: androidx.compose.ui.unit.Dp,
    favorite: @Composable () -> Unit,
) {
    val min = day?.minTemp ?: forecast.minTemp
    val max = day?.maxTemp ?: forecast.maxTemp
    Column(Modifier.widthIn(max = 840.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val artworkHeight = (maxWidth / 1.3f).coerceAtMost(artworkMaxHeight)
            Box(
                Modifier.fillMaxWidth().height(artworkHeight).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                de.mm20.launcher2.ui.component.weather.TelosWeatherAtmosphere(
                    kind = de.mm20.launcher2.ui.component.weather.weatherAtmosphereKind(
                        forecast.icon, forecast.night, forecast.condition,
                    ),
                    modifier = Modifier.matchParentSize(),
                    accent = MaterialTheme.colorScheme.primary,
                )
                WeatherArtwork(forecast.toUIWeatherIcon(), forecast.night, Modifier.size(172.dp).padding(12.dp))
                if (photoRevision != null) {
                    val context = LocalContext.current
                    key(photoRevision) {
                        AsyncImage(
                            model = remember(context) {
                                ImageRequest.Builder(context).data(weatherPhotoFile(context))
                                    .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
                            },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(formatTemp(forecast.temperature - 273.15, imperial) + if (imperial) "F" else "C",
                style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Thin)
            if (min != null && max != null) {
                Text("${formatTemp(max - 273.15, imperial)} / ${formatTemp(min - 273.15, imperial)}",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Thin)
            }
        }
        Text(weatherDate(forecast.timestamp, "EEE, d MMM"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(locationName, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            favorite()
        }
        Text(forecast.condition, style = MaterialTheme.typography.bodyLarge)
        forecast.precipitation?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(I18nR.string.weather_forecast_precipitation), style = MaterialTheme.typography.bodyMedium)
                Text(precipitationAmount(it, imperial), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun WeatherSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier.widthIn(max = 840.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(title).uppercase(locale),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
internal fun ForecastDetailsDialog(
    title: String,
    forecasts: List<Forecast>,
    imperial: Boolean,
    initialHour: Long? = null,
    onDismiss: () -> Unit,
) {
    val is24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = virtualAppPopup()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(I18nR.string.hc_close))
                    }
                }
                val startIndex = forecasts.indexOfFirst { it.timestamp == initialHour }.coerceAtLeast(0)
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    items(forecasts) { forecast ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                WeatherArtwork(forecast.toUIWeatherIcon(), forecast.night, Modifier.size(48.dp), forecast.condition)
                                forecast.precipProbability?.let { Text("$it%", color = MaterialTheme.colorScheme.primary) }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(weatherDate(forecast.timestamp, if (is24h) "EEE, d MMM · HH:mm" else "EEE, d MMM · h:mm a"), style = MaterialTheme.typography.titleMedium)
                                Text(formatTemp(forecast.temperature - 273.15, imperial), style = MaterialTheme.typography.titleLarge)
                                Text(forecast.condition, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                forecast.windSpeed?.let { speed ->
                                    val direction = forecast.windDirection?.let {
                                        " · " + stringResource(I18nR.string.weather_dashboard_wind_from, it.roundToInt())
                                    }.orEmpty()
                                    Text("${stringResource(I18nR.string.weather_metric_wind)}: ${formatWind(speed, imperial)}$direction")
                                }
                                forecast.humidity?.let { Text("${stringResource(I18nR.string.weather_metric_humidity)}: ${it.roundToInt()}%") }
                                forecast.uvIndex?.let { Text("${stringResource(I18nR.string.weather_metric_uv)}: ${it.roundToInt()}") }
                                forecast.precipitation?.let {
                                    Text("${stringResource(I18nR.string.weather_forecast_precipitation)}: ${precipitationAmount(it, imperial)}")
                                }
                                forecast.pressure?.let {
                                    Text("${stringResource(I18nR.string.weather_metric_pressure)}: ${it.roundToInt()} hPa")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyOverview(
    days: List<DailyForecast>,
    imperial: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeatherAction(BaseR.drawable.arrow_back_24px, I18nR.string.hc_back, onClick = onDismiss)
                    Text(stringResource(I18nR.string.weather_dashboard_daily), style = MaterialTheme.typography.titleLarge)
                }
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    items(days, key = { it.timestamp }) { day ->
                        Row(Modifier.fillMaxWidth().clickable { onSelect(day.timestamp) },
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                WeatherArtwork(dayToUIWeatherIcon(day.icon), false, Modifier.size(48.dp))
                                day.hourlyForecasts.mapNotNull { it.precipProbability }.maxOrNull()?.let {
                                    Text("$it%", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(weatherDate(day.timestamp, "EEEE d MMMM").uppercase(LocalConfiguration.current.locales[0]),
                                    style = MaterialTheme.typography.titleMedium)
                                Text("${formatTemp(day.maxTemp - 273.15, imperial)} / ${formatTemp(day.minTemp - 273.15, imperial)}")
                                // Keep the two nighttime periods on either side of daylight separate.
                                val periods = remember(day) { forecastPeriods(day.hourlyForecasts) }
                                periods.forEach { hours ->
                                    val typical = hours.groupBy { it.icon }.values.maxBy { it.size }.first()
                                    val wind = hours.filter { it.windSpeed != null }.maxByOrNull { it.windSpeed!! }
                                    val chance = hours.mapNotNull { it.precipProbability }.maxOrNull()
                                    val summary = listOfNotNull(
                                        typical.condition,
                                        wind?.let { formatWind(it.windSpeed!!, imperial) },
                                        wind?.windDirection?.let { stringResource(I18nR.string.weather_dashboard_wind_from, it.roundToInt()) },
                                        chance?.let { stringResource(I18nR.string.weather_dashboard_probability) + " $it%" },
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        WeatherArtwork(typical.toUIWeatherIcon(), typical.night, Modifier.size(24.dp))
                                        Column {
                                            Text(weatherDate(hours.first().timestamp, "HH:mm") + " – " +
                                                weatherDate(hours.last().timestamp, "HH:mm"))
                                            Text(summary.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourlyForecastStrip(forecasts: List<Forecast>, imperial: Boolean, onSelect: (Long) -> Unit) {
    val is24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(forecasts) { item ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.widthIn(min = 54.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onSelect(item.timestamp) }
                    .padding(4.dp),
            ) {
                Text(formatTemp(item.temperature - 273.15, imperial), fontWeight = FontWeight.SemiBold)
                Text(item.precipProbability?.let { "$it%" } ?: "—", color = MaterialTheme.colorScheme.primary)
                WeatherArtwork(item.toUIWeatherIcon(), item.night, Modifier.size(36.dp), item.condition)
                Text(item.windSpeed?.let { formatWind(it, imperial) } ?: "—", style = MaterialTheme.typography.labelMedium)
                Text(weatherDate(item.timestamp, if (is24h) "HH:mm" else "h:mm a"), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun DailyForecastCard(daily: List<DailyForecast>, imperial: Boolean, onOverview: () -> Unit, onSelect: (Long) -> Unit) {
    val low = remember(daily) { daily.minOf { it.minTemp } }
    val span = remember(daily) { (daily.maxOf { it.maxTemp } - low).coerceAtLeast(1.0) }
    WeatherSection(I18nR.string.weather_dashboard_daily) {
        TextButton(onClick = onOverview) { Text(stringResource(I18nR.string.hc_details)) }
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(daily, key = { it.timestamp }) { day ->
                val probability = remember(day) { day.hourlyForecasts.mapNotNull { it.precipProbability }.maxOrNull() }
                val high = ((day.maxTemp - low) / span).toFloat()
                val lowFraction = ((day.minTemp - low) / span).toFloat()
                val track = Color.Transparent
                val ink = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFF5146), Color(0xFFFFB57A)))
                Column(
                    Modifier.widthIn(min = 54.dp).clip(MaterialTheme.shapes.small)
                        .clickable { onSelect(day.timestamp) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(formatTemp(day.maxTemp - 273.15, imperial))
                    androidx.compose.foundation.Canvas(Modifier.size(width = 8.dp, height = 54.dp)) {
                        val x = size.width / 2
                        drawLine(track, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), size.width / 2)
                        drawLine(
                            ink, androidx.compose.ui.geometry.Offset(x, size.height * (1f - high)),
                            androidx.compose.ui.geometry.Offset(x, size.height * (1f - lowFraction)),
                            strokeWidth = size.width / 2, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                    Text(formatTemp(day.minTemp - 273.15, imperial), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(probability?.let { "$it%" } ?: "—", color = MaterialTheme.colorScheme.primary)
                    WeatherArtwork(dayToUIWeatherIcon(day.icon), false, Modifier.size(36.dp))
                    Text(weatherDate(day.timestamp, "EEE d"), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun weatherDate(timestamp: Long, pattern: String): String {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    return remember(timestamp, pattern, locale) {
        Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern(pattern, locale))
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

internal fun formatWind(metersPerSecond: Double, imperial: Boolean): String =
    if (imperial) "${(metersPerSecond * 2.23694).roundToInt()} mph"
    else "${(metersPerSecond * 3.6).roundToInt()} km/h"

internal fun formatTemp(celsius: Double, imperial: Boolean): String {
    return if (imperial) {
        "${((celsius * 9 / 5) + 32).roundToInt()}°"
    } else {
        "${celsius.roundToInt()}°"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayWeatherQuickStrip(
    forecast: Forecast,
    today: DailyForecast?,
    extra: WeatherDashboardData?,
    isImperial: Boolean,
) {
    val tempC = forecast.temperature - 273.15
    val feelsLikeC = extra?.conditions?.feelsLikeCelsius ?: tempC
    val feelsLikeStr = formatTemp(feelsLikeC, isImperial)
    val hiLo = today?.let { "${formatTemp(it.maxTemp - 273.15, isImperial)}/${formatTemp(it.minTemp - 273.15, isImperial)}" }
    val rainPct = forecast.precipProbability?.let { "$it%" }
    val windStr = forecast.windSpeed?.let { formatWind(it, isImperial) }
    val uvStr = forecast.uvIndex?.let { "UV ${it.roundToInt()}" }
    val aqiStr = extra?.air?.usIndex?.let { "AQI $it" }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(
                onClick = {},
                label = { Text("${stringResource(I18nR.string.weather_metric_feels_like)} $feelsLikeStr") },
            )
            hiLo?.let {
                AssistChip(onClick = {}, label = { Text(it) })
            }
            rainPct?.let {
                AssistChip(onClick = {}, label = { Text("☔ $it") })
            }
            windStr?.let {
                AssistChip(onClick = {}, label = { Text(it) })
            }
            uvStr?.let {
                AssistChip(onClick = {}, label = { Text(it) })
            }
            aqiStr?.let {
                AssistChip(onClick = {}, label = { Text(it) })
            }
        }
    }
}

@Composable
private fun TodayWeatherAdviceCard(
    forecast: Forecast,
    extra: WeatherDashboardData?,
) {
    val feelsC = extra?.conditions?.feelsLikeCelsius ?: (forecast.temperature - 273.15)
    val rainPct = forecast.precipProbability ?: 0
    val uv = forecast.uvIndex ?: 0.0
    val windKmh = (forecast.windSpeed ?: 0.0) * 3.6

    val tips = buildList {
        if (rainPct >= 40) {
            add("☔ " + stringResource(I18nR.string.weather_today_tip_umbrella))
        }
        val clothingRes = when {
            feelsC < 8.0 -> I18nR.string.weather_today_tip_cold
            feelsC < 16.0 -> I18nR.string.weather_today_tip_chilly
            feelsC < 25.0 -> I18nR.string.weather_today_tip_mild
            else -> I18nR.string.weather_today_tip_hot
        }
        add("🧥 " + stringResource(clothingRes))
        if (uv >= 6.0) {
            add("🕶️ " + stringResource(I18nR.string.weather_today_tip_uv))
        }
        if (windKmh >= 28.0) {
            add("💨 " + stringResource(I18nR.string.weather_today_tip_windy))
        }
    }

    if (tips.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(I18nR.string.weather_today_advice_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            tips.forEach { tip ->
                Text(
                    text = tip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

