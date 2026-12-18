package de.mm20.launcher2.weather

import de.mm20.launcher2.i18n.R as I18nR

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.view.View
import de.mm20.launcher2.base.R as BaseR
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import android.content.Intent

import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.mm20.launcher2.database.AppDatabase
import de.mm20.launcher2.preferences.MeasurementSystem
import de.mm20.launcher2.preferences.weather.WeatherSettings
import de.mm20.launcher2.search.VirtualAppAppearance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class WeatherOngoingNotifier(
    private val context: Context,
    private val database: AppDatabase,
    private val settings: WeatherSettings,
) {

    private val notificationUpdates = Mutex()

    suspend fun update() = notificationUpdates.withLock { updateLocked() }

    private suspend fun updateLocked() {
        val enabled = settings.ongoingNotificationEnabled.first()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        if (!enabled) {
            manager.cancel(NOTIFICATION_ID)
            return
        }

        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val cached = database.weatherDao().getForecasts().first().map { Forecast(it) }
        val forecasts = currentForecastWindow(cached, System.currentTimeMillis())
        if (forecasts.isEmpty()) {
            manager.cancel(NOTIFICATION_ID)
            return
        }

        val current = forecasts.first()
        val system = settings.measurementSystem.first()
        val isImperial = system == MeasurementSystem.UnitedStates

        val locationName = current.location.ifBlank { context.getString(I18nR.string.widget_name_weather) }
        val tempC = current.temperature - KELVIN

        val tempStr = formatTemp(tempC, isImperial)

        val today = notificationDay(cached, current, ZoneId.systemDefault())
        val todayMin = today.minOfOrNull { it.temperature - KELVIN } ?: tempC
        val todayMax = today.maxOfOrNull { it.temperature - KELVIN } ?: tempC
        val minMaxStr = "${formatTemp(todayMax, isImperial)}/${formatTemp(todayMin, isImperial)}"

        val humidity = current.humidity?.let { "${it.roundToInt()}%" }
        val windSpeed = current.windSpeed?.let { speed ->
            if (isImperial) "${(speed * 2.23694).roundToInt()} mph"
                else "${(speed * 3.6).roundToInt()} km/h"
        }
        val wind = windSpeed?.let { "${context.getString(I18nR.string.weather_metric_wind)}: $it" }
        val uvValue = current.uvIndex?.roundToInt()
        val uv = uvValue?.let { "${context.getString(I18nR.string.weather_metric_uv)}: $it" }
        val pressureValue = current.pressure?.roundToInt()
        val pressure = pressureValue?.let {
            "${context.getString(I18nR.string.weather_metric_pressure)}: $it hPa"
        }
        val metrics = listOfNotNull(wind, humidity, uv, pressure).joinToString("  ·  ")

        manager.deleteNotificationChannel("weather_ongoing_channel")
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(I18nR.string.preference_weather_ongoing_notification),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val title = "$tempStr - $locationName"
        val summaryLine = listOfNotNull(minMaxStr, current.precipProbability?.let { "$it%" }).joinToString(" | ")
        val conditionLine = listOf(current.condition, minMaxStr).filter { it.isNotBlank() }.joinToString(" · ")
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
        val pendingIntent = weatherNotificationIntent(context, NOTIFICATION_ID)
        val smallIconRes = de.mm20.launcher2.base.R.drawable.ic_glyph_weather
        val fontScale = context.resources.configuration.fontScale
        val compact = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_compact).apply {
            setImageViewResource(de.mm20.launcher2.weather.R.id.weather_notif_icon, notificationWeatherIcon(current.icon, current.night))
            setContentDescription(de.mm20.launcher2.weather.R.id.weather_notif_icon, current.condition)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_title, title)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_summary, conditionLine)
        }
        val canRefresh = settings.providerId.first() != de.mm20.launcher2.weather.breezy.BreezyWeatherProvider.Id
        val expanded = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_expanded).apply {
            setImageViewResource(de.mm20.launcher2.weather.R.id.weather_notif_icon, notificationWeatherIcon(current.icon, current.night))
            setContentDescription(de.mm20.launcher2.weather.R.id.weather_notif_icon, current.condition)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_title, title)
            setTextViewText(R.id.weather_notif_summary, summaryLine)
            setViewVisibility(R.id.weather_notif_settings, View.VISIBLE)
            setOnClickPendingIntent(R.id.weather_notif_settings, weatherSettingsIntent(context))
            if (canRefresh) {
                setViewVisibility(R.id.weather_notif_refresh, View.VISIBLE)
                val intent = Intent(context, WeatherRefreshReceiver::class.java)
                val refresh = PendingIntent.getBroadcast(context, NOTIFICATION_ID, intent, PendingIntent.FLAG_IMMUTABLE)
                setOnClickPendingIntent(R.id.weather_notif_refresh, refresh)
            }
            if (fontScale <= 1.15f && context.resources.configuration.screenWidthDp >= 360 && metrics.isNotEmpty()) {
                setViewVisibility(R.id.weather_notif_metrics, View.GONE)
                setViewVisibility(R.id.weather_notif_values, View.VISIBLE)
                removeAllViews(R.id.weather_notif_values)
                fun metric(icon: Int, value: String, description: String) {
                    val cell = android.widget.RemoteViews(context.packageName, R.layout.weather_notification_value)
                    cell.setTextViewText(R.id.weather_metric_value, value)
                    cell.setTextViewCompoundDrawablesRelative(R.id.weather_metric_value, icon, 0, 0, 0)
                    cell.setContentDescription(R.id.weather_metric_value, description)
                    addView(R.id.weather_notif_values, cell)
                }
                if (windSpeed != null && wind != null) metric(BaseR.drawable.air_20px, windSpeed, wind)
                humidity?.let { metric(BaseR.drawable.humidity_percentage_20px, it,
                    context.getString(I18nR.string.weather_metric_humidity) + " " + it) }
                uv?.let { metric(BaseR.drawable.light_mode_20px, uvValue.toString(), it) }
                pressure?.let { metric(BaseR.drawable.speed_24px, pressureValue.toString(), it) }
            } else {
                setTextViewText(R.id.weather_notif_metrics, metrics)
            }
            removeAllViews(de.mm20.launcher2.weather.R.id.weather_notif_hours)
            forecasts.take(notificationHourCount(context.resources.configuration.screenWidthDp, fontScale)).forEach { fc ->
                val hour = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_hour)
                val time = runCatching { Instant.ofEpochMilli(fc.timestamp).atZone(ZoneId.systemDefault()).format(timeFormat) }.getOrDefault("—")
                val probability = fc.precipProbability?.let { "$it%" }.orEmpty()
                val temp = formatTemp(fc.temperature - KELVIN, isImperial)
                hour.setTextViewText(de.mm20.launcher2.weather.R.id.weather_hour_time, time)
                hour.setTextViewText(de.mm20.launcher2.weather.R.id.weather_hour_precip, probability)
                hour.setImageViewResource(de.mm20.launcher2.weather.R.id.weather_hour_icon, notificationWeatherIcon(fc.icon, fc.night))
                hour.setContentDescription(de.mm20.launcher2.weather.R.id.weather_hour_icon, fc.condition)
                if (fontScale >= 1.5f) {
                    hour.setViewVisibility(de.mm20.launcher2.weather.R.id.weather_hour_precip, android.view.View.GONE)
                    hour.setTextViewText(de.mm20.launcher2.weather.R.id.weather_hour_temp, listOf(temp, probability).filter { it.isNotBlank() }.joinToString(" · "))
                } else {
                    hour.setTextViewText(de.mm20.launcher2.weather.R.id.weather_hour_temp, temp)
                }
                addView(de.mm20.launcher2.weather.R.id.weather_notif_hours, hour)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIconRes)
            .setLargeIcon(VirtualAppAppearance.largeIcon(context, "telos_weather_app"))
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setCustomContentView(compact)
            .setCustomBigContentView(expanded)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setSortKey("!")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun formatTemp(celsius: Double, imperial: Boolean): String {
        val valDeg = if (imperial) (celsius * 9 / 5 + 32).roundToInt() else celsius.roundToInt()
        return "$valDeg°"
    }

    companion object {
        const val CHANNEL_ID = "weather_ongoing_heads"
        const val NOTIFICATION_ID = 6150
        private const val KELVIN = 273.15
    }
}


class WeatherRefreshReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: WeatherRepository by inject()
    override fun onReceive(context: Context, intent: Intent) {
        repository.refreshForecasts()
    }
}

private fun weatherSettingsIntent(context: Context): PendingIntent =
    weatherNotificationIntent(context, WeatherOngoingNotifier.NOTIFICATION_ID, SettingsDeepLinkContract.ROUTE_WEATHER_INTEGRATION)

internal fun weatherNotificationIntent(
    context: Context,
    requestCode: Int,
    route: String = SettingsDeepLinkContract.ROUTE_WEATHER,
): PendingIntent {
    val launchIntent = Intent(
        Intent.ACTION_VIEW, null, context,
        Class.forName(de.mm20.launcher2.applock.SettingsDeepLinkContract.ACTIVITY_CLASS_NAME),
    ).apply {
        putExtra(
            de.mm20.launcher2.applock.SettingsDeepLinkContract.EXTRA_ROUTE,
            route,
        )
        // Extras are ignored when Android compares PendingIntents.
        if (route == SettingsDeepLinkContract.ROUTE_WEATHER_INTEGRATION) action = "de.mm20.launcher2.WEATHER_SETTINGS"
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return PendingIntent.getActivity(context, requestCode, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
