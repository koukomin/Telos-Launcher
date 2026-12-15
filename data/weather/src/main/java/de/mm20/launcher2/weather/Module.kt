package de.mm20.launcher2.weather

import de.mm20.launcher2.weather.breezy.BreezyWeatherProvider
import de.mm20.launcher2.weather.brightsky.BrightSkyProvider
import de.mm20.launcher2.weather.metno.MetNoProvider
import de.mm20.launcher2.weather.openmeteo.OpenMeteoProvider
import de.mm20.launcher2.weather.openmeteo.OpenMeteoModel
import de.mm20.launcher2.weather.openweathermap.OpenWeatherMapProvider
import de.mm20.launcher2.weather.plugin.PluginWeatherProvider
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val weatherModule = module {
    single<WeatherRepository> { WeatherRepositoryImpl(androidContext(), get(), get(), get()) }
    single { WeatherAlertManager(androidContext(), get(), get()) }
    single { WeatherOngoingNotifier(androidContext(), get(), get()) }
    factory<WeatherProvider> { (providerId: String) ->
        when (providerId) {
            NationalWeatherProvider.Id -> NationalWeatherProvider(androidContext())
            OpenMeteoProvider.Id -> OpenMeteoProvider(androidContext())
            OpenWeatherMapProvider.Id -> OpenWeatherMapProvider(androidContext())
            MetNoProvider.Id -> MetNoProvider(androidContext(), get())
            BrightSkyProvider.Id -> BrightSkyProvider(androidContext())
            BreezyWeatherProvider.Id -> BreezyWeatherProvider(androidContext())
            else -> OpenMeteoModel.entries.firstOrNull { it.id == providerId }
                ?.let { OpenMeteoProvider(androidContext(), it) }
                ?: PluginWeatherProvider(androidContext(), providerId)
        }
    }
}