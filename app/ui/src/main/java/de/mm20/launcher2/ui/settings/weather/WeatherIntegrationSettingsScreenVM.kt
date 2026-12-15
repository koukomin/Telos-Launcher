package de.mm20.launcher2.ui.settings.weather

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.plugins.PluginService
import de.mm20.launcher2.preferences.weather.WeatherAlertConfig
import de.mm20.launcher2.preferences.weather.WeatherSettings
import de.mm20.launcher2.weather.WeatherAlertManager
import kotlinx.coroutines.launch
import de.mm20.launcher2.weather.WeatherRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WeatherIntegrationSettingsScreenVM : ViewModel(), KoinComponent {
    private val repository: WeatherRepository by inject()
    private val weatherSettings: WeatherSettings by inject()
    private val pluginService: PluginService by inject()
    private val permissionsManager: PermissionsManager by inject()

    private val alertManager: WeatherAlertManager by inject()
    private val ongoingNotifier: de.mm20.launcher2.weather.WeatherOngoingNotifier by inject()

    val ongoingNotificationEnabled = weatherSettings.ongoingNotificationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setOngoingNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            weatherSettings.setOngoingNotificationEnabled(enabled)
            ongoingNotifier.update()
        }
    }

    val dailyNotificationMinute = weatherSettings.dailyNotificationMinute

    fun setDailyNotificationMinute(context: android.content.Context, minute: Int?) {
        viewModelScope.launch {
            weatherSettings.setDailyNotificationMinute(minute)
            de.mm20.launcher2.weather.DailyWeatherNotification.schedule(context, minute)
        }
    }

    val availableProviders = repository.getProviders()

    val alerts = weatherSettings.alerts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeatherAlertConfig())

    fun updateAlerts(block: (WeatherAlertConfig) -> WeatherAlertConfig) {
        weatherSettings.updateAlerts(block)
    }

    /** Shows a test notification, calls [done] with whether it could be shown */
    fun sendTestAlert(done: (Boolean) -> Unit) {
        viewModelScope.launch { done(alertManager.sendTest()) }
    }

    val weatherProvider = weatherSettings.providerId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setWeatherProvider(provider: String) {
        weatherSettings.setProvider(provider)
    }

    val weatherProviderPluginState = weatherProvider.flatMapLatest {
        it?.let { pluginService.getPluginWithState(it) } ?: flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val autoLocation = weatherSettings.autoLocation
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setAutoLocation(autoLocation: Boolean) {
        weatherSettings.setAutoLocation(autoLocation)
    }

    val location = weatherSettings.autoLocation.flatMapLatest {
        if (it) {
            repository.getForecasts(limit = 1).map { it.firstOrNull()?.location }
        } else {
            weatherSettings.location.map { it?.name }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val hasLocationPermission = permissionsManager.hasPermission(PermissionGroup.Location)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun requestLocationPermission(activity: AppCompatActivity) {
        permissionsManager.requestPermission(activity, PermissionGroup.Location)
    }

    fun clearWeatherData() {
        repository.deleteForecasts()
    }

}