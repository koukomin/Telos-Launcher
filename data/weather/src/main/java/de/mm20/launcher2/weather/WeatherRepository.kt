package de.mm20.launcher2.weather
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Context
import android.util.Log
import androidx.work.*
import de.mm20.launcher2.database.AppDatabase
import de.mm20.launcher2.devicepose.DevicePoseProvider
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.plugin.PluginApi
import de.mm20.launcher2.plugin.PluginRepository
import de.mm20.launcher2.plugin.PluginType
import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.preferences.weather.WeatherSettings
import de.mm20.launcher2.weather.breezy.BreezyWeatherProvider
import de.mm20.launcher2.weather.brightsky.BrightSkyProvider
import de.mm20.launcher2.weather.metno.MetNoProvider
import de.mm20.launcher2.weather.openmeteo.OpenMeteoProvider
import de.mm20.launcher2.weather.openmeteo.OpenMeteoModel
import de.mm20.launcher2.weather.openweathermap.OpenWeatherMapProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Duration
import java.util.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface WeatherRepository {
    fun getActiveProvider(): Flow<WeatherProviderInfo?>
    fun getProviders(): Flow<List<WeatherProviderInfo>>
    fun searchLocations(query: String): Flow<List<WeatherLocation>>

    fun getForecasts(limit: Int? = null): Flow<List<Forecast>>
    fun getDailyForecasts(): Flow<List<DailyForecast>>

    fun refreshForecasts()
    fun deleteForecasts()
}

internal class WeatherRepositoryImpl(
    private val context: Context,
    private val database: AppDatabase,
    private val settings: WeatherSettings,
    private val pluginRepository: PluginRepository
) : WeatherRepository, KoinComponent {

    private val scope = CoroutineScope(Job() + Dispatchers.Default)

    private val permissionsManager: PermissionsManager by inject()

    private val hasLocationPermission = permissionsManager.hasPermission(PermissionGroup.Location)

    override fun getForecasts(limit: Int?): Flow<List<Forecast>> {
        return database.weatherDao().getForecasts(limit ?: 99999)
            .map { it.map { Forecast(it) } }
    }

    override fun getDailyForecasts(): Flow<List<DailyForecast>> {
        return database.weatherDao().getForecasts()
            .map { it.map { Forecast(it) } }
            .map {
                groupForecastsPerDay(it)
            }
    }

    override fun searchLocations(query: String): Flow<List<WeatherLocation>> {
        return settings.providerId.mapLatest { id ->
            WeatherProvider.getInstance(id).findLocation(query)
        }
    }

    init {
        scope.launch {
            hasLocationPermission.collectLatest { granted ->
                if (granted && settings.first().forecastTarget.useDeviceLocation) requestUpdate()
            }
        }
        scope.launch {
            settings.map { it.provider }.distinctUntilChanged().collectLatest { id ->
                val manager = WorkManager.getInstance(context)
                if (id == BreezyWeatherProvider.Id) {
                    // Breezy sends forecasts to Telos; it has no pull operation.
                    manager.cancelUniqueWork("weather")
                } else {
                    val provider = WeatherProvider.getInstance(id)
                    val weatherRequest =
                        PeriodicWorkRequestBuilder<WeatherUpdateWorker>(Duration.ofMillis(provider.getUpdateInterval()))
                            .setConstraints(Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .setRequiresBatteryNotLow(true)
                                .build())
                            .build()
                    manager.enqueueUniquePeriodicWork("weather", ExistingPeriodicWorkPolicy.UPDATE, weatherRequest)
                }
            }
        }
        scope.launch {
            settings.map { it.forecastTarget }.distinctUntilChanged().collectLatest { target ->
                if (target.provider != BreezyWeatherProvider.Id) requestUpdate()
            }
        }
    }

    private fun groupForecastsPerDay(forecasts: List<Forecast>): List<DailyForecast> {
        val dailyForecasts = mutableListOf<DailyForecast>()
        val zone = java.time.ZoneId.systemDefault()
        var currentDay: java.time.LocalDate? = null
        var currentDayForecasts: MutableList<Forecast> = mutableListOf()
        for (fc in forecasts) {
            val day = java.time.Instant.ofEpochMilli(fc.timestamp).atZone(zone).toLocalDate()
            if (currentDay != day) {
                if (currentDayForecasts.isNotEmpty()) {
                    dailyForecasts.add(
                        DailyForecast(
                            timestamp = currentDayForecasts.first().timestamp,
                            minTemp = currentDayForecasts.minByOrNull { it.temperature }?.temperature
                                ?: 0.0,
                            maxTemp = currentDayForecasts.maxByOrNull { it.temperature }?.temperature
                                ?: 0.0,
                            hourlyForecasts = currentDayForecasts
                        )
                    )
                    currentDayForecasts = mutableListOf()
                }
                currentDay = day
            }
            currentDayForecasts.add(fc)
        }
        if (currentDayForecasts.isNotEmpty()) {
            dailyForecasts.add(
                DailyForecast(
                    timestamp = currentDayForecasts.first().timestamp,
                    minTemp = currentDayForecasts.minByOrNull { it.temperature }?.temperature
                        ?: 0.0,
                    maxTemp = currentDayForecasts.maxByOrNull { it.temperature }?.temperature
                        ?: 0.0,
                    hourlyForecasts = currentDayForecasts
                )
            )
        }
        return dailyForecasts
    }


    private fun requestUpdate(force: Boolean = false) {
        val weatherRequest = OneTimeWorkRequestBuilder<WeatherUpdateWorker>()
            .addTag("weather")
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(WeatherUpdateWorker.FORCE_REFRESH to force))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            if (force) "weather-refresh" else "weather-update",
            if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            weatherRequest,
        )
    }

    override fun refreshForecasts() {
        requestUpdate(force = true)
    }

    override fun deleteForecasts() {
        scope.launch(Dispatchers.IO) {
            WeatherUpdateWorker.updates.withLock {
                database.weatherDao().deleteAll()
                settings.setLastUpdate(0L)
            }
            requestUpdate(force = true)
        }
    }

    override fun getActiveProvider(): Flow<WeatherProviderInfo?> {
        return settings.providerId.flatMapLatest { id ->
            getProviders().map {
                it.find { it.id == id }
            }
        }
    }

    override fun getProviders(): Flow<List<WeatherProviderInfo>> {
        val providers = mutableListOf<WeatherProviderInfo>()
        providers.add(WeatherProviderInfo(NationalWeatherProvider.Id, NationalWeatherProvider.Label))
        providers.add(
            WeatherProviderInfo(
                OpenMeteoProvider.Id,
                context.getString(I18nR.string.provider_openmeteo)
            )
        )
        providers += OpenMeteoModel.entries.map { WeatherProviderInfo(it.id, it.label) }
        providers.add(
            WeatherProviderInfo(
                BrightSkyProvider.Id,
                context.getString(I18nR.string.provider_brightsky)
            )
        )
        if (OpenWeatherMapProvider.isAvailable(context)) {
            providers.add(
                WeatherProviderInfo(
                    OpenWeatherMapProvider.Id,
                    context.getString(I18nR.string.provider_openweathermap)
                )
            )
        }
        if (MetNoProvider.isAvailable(context)) {
            providers.add(
                WeatherProviderInfo(
                    MetNoProvider.Id,
                    context.getString(I18nR.string.provider_metno)
                )
            )
        }
        if (BreezyWeatherProvider.isAvailable(context)) {
            providers.add(
                WeatherProviderInfo(
                    BreezyWeatherProvider.Id,
                    context.getString(I18nR.string.provider_breezy),
                    managedLocation = true
                )
            )
        }
        val pluginProviders = pluginRepository.findMany(type = PluginType.Weather, enabled = true)
        return pluginProviders.map {
            providers + it.mapNotNull {
                val config = PluginApi(it.authority, context.contentResolver).getWeatherPluginConfig() ?: return@mapNotNull null
                WeatherProviderInfo(it.authority, it.label, config.managedLocation)
            }
        }
    }
}

class WeatherUpdateWorker(
    val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params), KoinComponent {

    private val appDatabase: AppDatabase by inject()
    private val settings: WeatherSettings by inject()
    private val locationProvider: DevicePoseProvider by inject()
    private val alertManager: WeatherAlertManager by inject()
    private val ongoingNotifier: WeatherOngoingNotifier by inject()

    override suspend fun doWork(): Result = updates.withLock { updateForecast() }

    private suspend fun updateForecast(): Result {
        if (android.util.Log.isLoggable("WeatherUpdateWorker", android.util.Log.DEBUG)) {
            Log.d("WeatherUpdateWorker", "Requesting weather data")
        }
        val settingsData = settings.first()
        val target = settingsData.forecastTarget
        if (target.provider == BreezyWeatherProvider.Id) return Result.success()
        val provider = WeatherProvider.getInstance(target.provider)
        val now = System.currentTimeMillis()
        val force = inputData.getBoolean(FORCE_REFRESH, false)
        if (!shouldFetchWeather(force, settingsData.lastUpdate, now, provider.getUpdateInterval())) {
            notifyForecast()
            return Result.success()
        }

        var deviceLocation: LatLon? = null
        val weatherData = if (target.useDeviceLocation) {
            val latLon = getLastKnownLocation() ?: settingsData.lastLocation ?: return Result.failure()
            deviceLocation = latLon
            provider.getWeatherData(latLon.lat, latLon.lon)
        } else {
            val location = target.location ?: return Result.failure()
            provider.getWeatherData(location)
        }

        val updatedAt = System.currentTimeMillis()
        val in7Days = updatedAt + Duration.ofDays(7).toMillis()
        val usefulForecast = weatherData.orEmpty()
            .filter { it.timestamp < in7Days }
            .sortedBy { it.timestamp }
        if (usefulForecast.isEmpty()) return Result.retry()
        // If the selected source changed during the fetch, retry against the current selection.
        if (settings.first().forecastTarget != target) return Result.retry()

        appDatabase.weatherDao().replaceAll(usefulForecast.map { it.toDatabaseEntity() })
        settings.recordForecastUpdate(target, updatedAt, deviceLocation)
        if (settings.first().forecastTarget == target) notifyForecast()
        return Result.success()
    }

    private suspend fun notifyForecast() = notifyWeatherForecast(alertManager, ongoingNotifier)

    private suspend fun getLastKnownLocation(): LatLon? {
        val location = withTimeoutOrNull(15_000) {
            locationProvider.getLocation(minTimeMs = 15_000, minDistanceM = 100f, skipCache = false).firstOrNull()
        } ?: locationProvider.lastCachedLocation
        return location?.let { LatLon(it.latitude, it.longitude) }
    }

    companion object {
        internal const val FORCE_REFRESH = "force_refresh"
        internal val updates = Mutex()
    }
}

internal suspend fun notifyWeatherForecast(alertManager: WeatherAlertManager, ongoingNotifier: WeatherOngoingNotifier) {
    for (notify in listOf<suspend () -> Unit>({ alertManager.check() }, { ongoingNotifier.update() })) {
        try {
            notify()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("WeatherUpdateWorker", "Could not update weather notification", failure)
        }
    }
}

internal fun shouldFetchWeather(force: Boolean, lastUpdate: Long, now: Long, interval: Long): Boolean =
    force || lastUpdate <= 0L || now < lastUpdate || now - lastUpdate >= interval
