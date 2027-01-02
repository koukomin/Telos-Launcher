package de.mm20.launcher2.ui.settings.weather
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.Manifest
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import de.mm20.launcher2.ui.component.preferences.ListPreferenceItem
import de.mm20.launcher2.ui.component.preferences.SliderPreference
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.ktx.sendWithBackgroundPermission
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.plugin.PluginState
import de.mm20.launcher2.feature.weather.BuildConfig
import de.mm20.launcher2.ui.common.WeatherLocationSearchDialog
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.locale.LocaleSettingsRoute
import de.mm20.launcher2.weather.breezy.BreezyWeatherProvider

@Composable
fun WeatherIntegrationSettingsScreen() {
    val viewModel: WeatherIntegrationSettingsScreenVM = viewModel()
    val context = LocalContext.current
    val backStack = LocalBackStack.current

    val availableProviders by viewModel.availableProviders.collectAsStateWithLifecycle(emptyList())
    val weatherProvider by viewModel.weatherProvider.collectAsStateWithLifecycle()

    val selectedProviderInfo by remember {
        derivedStateOf { availableProviders.find { it.id == weatherProvider } }
    }

    val pluginState by viewModel.weatherProviderPluginState.collectAsStateWithLifecycle(
        null,
        minActiveState = Lifecycle.State.RESUMED
    )

    PreferenceScreen(
        title = stringResource(I18nR.string.preference_screen_weatherwidget),
        helpUrl = "https://koukomin.github.io/Telos-Launcher/docs/user-guide/integrations/weather"
    ) {
        item {
            PreferenceCategory {
                VirtualAppLockPreference(appId = "weather")
                val state = pluginState?.state
                if (state is PluginState.SetupRequired) {
                    Banner(
                        modifier = Modifier.padding(16.dp),
                        text = state.message
                            ?: stringResource(I18nR.string.plugin_state_setup_required),
                        icon = BaseR.drawable.error_24px,
                        primaryAction = {
                            TextButton(onClick = {
                                try {
                                    state.setupActivity.sendWithBackgroundPermission(context)
                                } catch (e: PendingIntent.CanceledException) {
                                    CrashReporter.logException(e)
                                }
                            }) {
                                Text(stringResource(I18nR.string.plugin_action_setup))
                            }
                        }
                    )
                }
                ListPreference(
                    title = stringResource(I18nR.string.preference_weather_provider),
                    items = availableProviders.map {
                        it.name to it.id
                    },
                    onValueChanged = {
                        if (it != null) viewModel.setWeatherProvider(it)
                    },
                    value = weatherProvider
                )
            }

        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_category_location)) {
                if (selectedProviderInfo?.id == BreezyWeatherProvider.Id) {
                    Preference(
                        title = stringResource(I18nR.string.preference_location),
                        summary = stringResource(I18nR.string.preference_location_breezy),
                        onClick = {
                            val intent = context.packageManager.getLaunchIntentForPackage("org.breezyweather")
                            if (intent == null) {
                                Toast.makeText(context, I18nR.string.all2_weather_breezy_missing, Toast.LENGTH_LONG).show()
                            } else {
                                context.tryStartActivity(intent)
                            }
                        }
                    )
                } else if (selectedProviderInfo?.managedLocation == true) {
                    Preference(
                        title = stringResource(I18nR.string.preference_location_managed),
                        summary = stringResource(I18nR.string.preference_location_managed_summary),
                        enabled = false
                    )
                } else {
                    val hasPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
                    val autoLocation by viewModel.autoLocation.collectAsStateWithLifecycle()
                    GuardedPreference(
                        locked = hasPermission == false,
                        description = stringResource(I18nR.string.missing_permission_auto_location),
                        onUnlock = {
                            viewModel.requestLocationPermission(context as AppCompatActivity)
                        }
                    ) {
                        SwitchPreference(
                            title = stringResource(I18nR.string.preference_automatic_location),
                            summary = stringResource(I18nR.string.preference_automatic_location_summary),
                            value = autoLocation,
                            onValueChanged = {
                                viewModel.setAutoLocation(it)
                            }
                        )
                    }
                    val location by viewModel.location.collectAsStateWithLifecycle()
                    LocationPreference(
                        title = stringResource(I18nR.string.preference_location),
                        value = location,
                        enabled = !autoLocation,
                    )
                }
            }
        }
        item {
            val ongoingEnabled by viewModel.ongoingNotificationEnabled.collectAsStateWithLifecycle()
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (!granted) {
                    viewModel.setOngoingNotificationEnabled(false)
                    Toast.makeText(context, I18nR.string.all2_notification_permission_denied, Toast.LENGTH_LONG).show()
                }
            }
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_weather_ongoing_notification),
                    summary = stringResource(I18nR.string.preference_weather_ongoing_notification_summary),
                    value = ongoingEnabled,
                    onValueChanged = { on ->
                        viewModel.setOngoingNotificationEnabled(on)
                        if (on && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }
        }
        item {
            val dailyTimeRaw by viewModel.dailyNotificationMinute.collectAsStateWithLifecycle(null)
            val dailyTime = dailyTimeRaw?.takeIf { it in 0 until 24 * 60 }
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (!granted) {
                    viewModel.setDailyNotificationMinute(context.applicationContext, null)
                    Toast.makeText(context, I18nR.string.all2_notification_permission_denied, Toast.LENGTH_LONG).show()
                }
            }
            val is24Hour = android.text.format.DateFormat.is24HourFormat(context)
            val timeText = dailyTime?.let {
                java.time.LocalTime.of(it / 60, it % 60).format(
                    java.time.format.DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a")
                )
            }
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.weather_dashboard_daily),
                    summary = stringResource(I18nR.string.cal_repeat_daily),
                    value = dailyTime != null,
                    onValueChanged = { on ->
                        viewModel.setDailyNotificationMinute(context.applicationContext, if (on) 8 * 60 else null)
                        if (on && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                )
                dailyTime?.let { minute ->
                    Preference(
                        title = timeText.orEmpty(),
                        summary = stringResource(I18nR.string.all2_weather_daily_time_summary),
                        onClick = {
                            android.app.TimePickerDialog(context, { _, hour, min ->
                                viewModel.setDailyNotificationMinute(context.applicationContext, hour * 60 + min)
                            }, minute / 60, minute % 60, is24Hour).show()
                        },
                    )
                }
            }
        }
        item {
            val alerts by viewModel.alerts.collectAsStateWithLifecycle()
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (!granted) {
                    viewModel.updateAlerts { it.copy(enabled = false) }
                    Toast.makeText(context, I18nR.string.all2_notification_permission_denied, Toast.LENGTH_LONG).show()
                }
            }
            PreferenceCategory(title = stringResource(I18nR.string.preference_category_weather_alerts)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_weather_alerts),
                    summary = stringResource(I18nR.string.preference_weather_alerts_summary),
                    value = alerts.enabled,
                    onValueChanged = { on ->
                        viewModel.updateAlerts { it.copy(enabled = on) }
                        if (on && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
                if (alerts.enabled) {
                    ListPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_hours),
                        items = listOf(6, 12, 24, 48, 72).map { ListPreferenceItem(stringResource(I18nR.string.preference_weather_alerts_hours_value, it), it) },
                        value = alerts.hours,
                        onValueChanged = { h -> viewModel.updateAlerts { it.copy(hours = h) } },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_rain),
                        value = alerts.rain,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(rain = v) } },
                    )
                    if (alerts.rain) {
                        SliderPreference(
                            title = stringResource(I18nR.string.preference_weather_alerts_rain_probability, alerts.rainProbability),
                            value = alerts.rainProbability, min = 30, max = 100, step = 10,
                            onValueChanged = { v -> viewModel.updateAlerts { it.copy(rainProbability = v) } },
                        )
                    }
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_heavy_rain),
                        value = alerts.heavyRain,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(heavyRain = v) } },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_snow),
                        value = alerts.snow,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(snow = v) } },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_thunder),
                        value = alerts.thunder,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(thunder = v) } },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_heat),
                        value = alerts.heat,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(heat = v) } },
                    )
                    if (alerts.heat) {
                        SliderPreference(
                            title = stringResource(I18nR.string.preference_weather_alerts_heat_threshold, alerts.heatTemperature),
                            value = alerts.heatTemperature, min = 25, max = 50, step = 1,
                            onValueChanged = { v -> viewModel.updateAlerts { it.copy(heatTemperature = v) } },
                        )
                    }
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_frost),
                        value = alerts.frost,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(frost = v) } },
                    )
                    if (alerts.frost) {
                        SliderPreference(
                            title = stringResource(I18nR.string.preference_weather_alerts_frost_threshold, alerts.frostTemperature),
                            value = alerts.frostTemperature, min = -15, max = 5, step = 1,
                            onValueChanged = { v -> viewModel.updateAlerts { it.copy(frostTemperature = v) } },
                        )
                    }
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_wind),
                        value = alerts.wind,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(wind = v) } },
                    )
                    if (alerts.wind) {
                        SliderPreference(
                            title = stringResource(I18nR.string.preference_weather_alerts_wind_threshold, alerts.windSpeed),
                            value = alerts.windSpeed, min = 30, max = 120, step = 10,
                            onValueChanged = { v -> viewModel.updateAlerts { it.copy(windSpeed = v) } },
                        )
                    }
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_weather_alerts_uv),
                        value = alerts.uv,
                        onValueChanged = { v -> viewModel.updateAlerts { it.copy(uv = v) } },
                    )
                    if (alerts.uv) {
                        SliderPreference(
                            title = stringResource(I18nR.string.preference_weather_alerts_uv_threshold, alerts.uvIndex),
                            value = alerts.uvIndex, min = 5, max = 11, step = 1,
                            onValueChanged = { v -> viewModel.updateAlerts { it.copy(uvIndex = v) } },
                        )
                    }
                    var severeNotifEnabled by remember {
                        mutableStateOf(de.mm20.launcher2.weather.WeatherAlertEngine.isNotificationEnabled(context))
                    }
                    var severeVibrateEnabled by remember {
                        mutableStateOf(de.mm20.launcher2.weather.WeatherAlertEngine.isVibrationEnabled(context))
                    }
                    SwitchPreference(
                        title = stringResource(I18nR.string.telos_weather_alert_notif_title),
                        summary = stringResource(I18nR.string.telos_weather_alert_notif_summary),
                        value = severeNotifEnabled,
                        onValueChanged = { enabled ->
                            severeNotifEnabled = enabled
                            de.mm20.launcher2.weather.WeatherAlertEngine.setNotificationEnabled(context, enabled)
                        },
                    )
                    if (severeNotifEnabled) {
                        SwitchPreference(
                            title = stringResource(I18nR.string.telos_weather_alert_vibrate_title),
                            summary = stringResource(I18nR.string.telos_weather_alert_vibrate_summary),
                            value = severeVibrateEnabled,
                            onValueChanged = { enabled ->
                                severeVibrateEnabled = enabled
                                de.mm20.launcher2.weather.WeatherAlertEngine.setVibrationEnabled(context, enabled)
                            },
                        )
                    }
                    Preference(
                        title = stringResource(I18nR.string.preference_weather_alerts_test),
                        summary = stringResource(I18nR.string.preference_weather_alerts_test_summary),
                        onClick = {
                            viewModel.sendTestAlert { shown ->
                                if (!shown) Toast.makeText(context, I18nR.string.preference_weather_alerts_test_failed, Toast.LENGTH_LONG).show()
                            }
                        },
                    )
                }
            }
        }
        item {
            PreferenceCategory {
                Preference(
                    title = stringResource(I18nR.string.preference_measurement_system),
                    icon = BaseR.drawable.open_in_new_24px,
                    onClick = {
                        backStack.add(LocaleSettingsRoute)
                    }
                )
            }
        }
        if (BuildConfig.DEBUG) {
            item {
                var confirmClear by rememberSaveable { mutableStateOf(false) }
                if (confirmClear) {
                    AlertDialog(
                        onDismissRequest = { confirmClear = false },
                        title = { Text(stringResource(I18nR.string.all2_weather_clear_data)) },
                        text = { Text(stringResource(I18nR.string.all2_weather_clear_data_confirm)) },
                        dismissButton = {
                            TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = { viewModel.clearWeatherData(); confirmClear = false },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) { Text(stringResource(I18nR.string.all2_weather_clear_data)) }
                        },
                    )
                }
                PreferenceCategory(stringResource(I18nR.string.preference_category_debug)) {
                    Preference(
                        stringResource(I18nR.string.all2_weather_clear_data),
                        summary = stringResource(I18nR.string.all2_weather_clear_data_summary),
                        onClick = { confirmClear = true })
                }
            }
        }
    }
}

@Composable
fun LocationPreference(
    title: String,
    value: String?,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    Preference(
        title = title,
        summary = value ?: stringResource(I18nR.string.all2_weather_location_not_set),
        enabled = enabled,
        onClick = {
            showDialog = true
        }
    )
    WeatherLocationSearchDialog(
        expanded = showDialog,
        onDismissRequest = { showDialog = false }
    )
}