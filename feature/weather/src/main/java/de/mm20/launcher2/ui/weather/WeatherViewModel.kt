package de.mm20.launcher2.ui.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.preferences.MeasurementSystem
import de.mm20.launcher2.preferences.WeatherSavedLocation
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.preferences.weather.WeatherSettings
import de.mm20.launcher2.weather.DailyForecast
import de.mm20.launcher2.weather.Forecast
import de.mm20.launcher2.weather.WeatherRepository
import de.mm20.launcher2.weather.getCurrentForecasts
import de.mm20.launcher2.weather.weatherDashboardLocation
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WeatherViewModel : ViewModel(), KoinComponent {

    private val weatherRepository: WeatherRepository by inject()
    private val weatherSettings: WeatherSettings by inject()

    val location: StateFlow<WeatherLocation?> = weatherSettings.location
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val savedLocations: StateFlow<List<WeatherSavedLocation>> = weatherSettings.savedLocations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alertConfig = weatherSettings.alerts
    val flatIcons = weatherSettings.flatIcons

    fun setFlatIcons(enabled: Boolean) = weatherSettings.setFlatIcons(enabled)

    val canRefresh = weatherSettings.providerId.map { it != de.mm20.launcher2.weather.breezy.BreezyWeatherProvider.Id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val forecasts: StateFlow<List<Forecast>> = weatherRepository.getCurrentForecasts(48)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dashboardLocation = combine(weatherSettings, forecasts) { settings, cached ->
        weatherDashboardLocation(settings, cached.firstOrNull())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val dailyForecasts: StateFlow<List<DailyForecast>> = weatherRepository.getDailyForecasts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val measurementSystem: StateFlow<MeasurementSystem> = weatherSettings.measurementSystem
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MeasurementSystem.Metric)

    fun setLocation(location: WeatherLocation) {
        viewModelScope.launch {
            weatherSettings.setLocation(location)
        }
    }

    fun addSavedLocation(name: String, lat: Double, lon: Double) {
        weatherSettings.addSavedLocation(WeatherSavedLocation(name, lat, lon))
    }

    fun renameSavedLocation(city: WeatherSavedLocation, name: String) {
        weatherSettings.renameSavedLocation(city, name)
    }

    fun removeSavedLocation(name: String) {
        weatherSettings.removeSavedLocation(name)
    }

    fun refresh() {
        weatherRepository.refreshForecasts()
    }
}
