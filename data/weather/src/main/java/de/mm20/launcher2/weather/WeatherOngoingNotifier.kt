package de.mm20.launcher2.weather

import de.mm20.launcher2.i18n.R as I18nR

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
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

        val forecasts = currentForecastWindow(database.weatherDao().getForecasts().first().map { Forecast(it) }, System.currentTimeMillis())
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

        val todayMin = forecasts.take(24).minOfOrNull { it.temperature - KELVIN } ?: tempC
        val todayMax = forecasts.take(24).maxOfOrNull { it.temperature - KELVIN } ?: tempC
        val minMaxStr = "${formatTemp(todayMax, isImperial)}/${formatTemp(todayMin, isImperial)}"

        val humidity = current.humidity?.let { "${it.roundToInt()}%" }
        val wind = current.windSpeed?.let { speed ->
            val displaySpeed = if (isImperial) "${(speed * 2.23694).roundToInt()} mph"
                else "${(speed * 3.6).roundToInt()} km/h"
            "${context.getString(I18nR.string.weather_metric_wind)}: $displaySpeed"
        }
        val uv = current.uvIndex?.let { "${context.getString(I18nR.string.weather_metric_uv)}: ${it.roundToInt()}" }
        val pressure = current.pressure?.let {
            "${context.getString(I18nR.string.weather_metric_pressure)}: ${it.roundToInt()} hPa"
        }
        val metrics = listOfNotNull(minMaxStr, humidity, wind, uv, pressure).joinToString("  ")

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

        // Summary Text
        val title = "$tempStr - $locationName"
        val summaryLine = listOfNotNull(minMaxStr, humidity).joinToString(" | ")

        // Build Hourly Strip for BigText
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
        val hourlyItems = forecasts.take(8).joinToString("  ") { fc ->
            val h = try {
                Instant.ofEpochMilli(fc.timestamp).atZone(ZoneId.systemDefault()).format(timeFormat)
            } catch (e: Exception) { "12:00" }
            val precip = fc.precipProbability?.let { "$it% " }.orEmpty()
            val t = formatTemp(fc.temperature - KELVIN, isImperial)
            val iconEmoji = when (fc.icon) {
                Forecast.RAIN, Forecast.HEAVY_RAIN, Forecast.LIGHT_RAIN -> "🌧"
                Forecast.CLEAR -> if (fc.night) "🌙" else "☀️"
                Forecast.SNOW -> "❄️"
                Forecast.THUNDER, Forecast.THUNDERSTORM -> "🌩"
                else -> "☁️"
            }
            "$h: $t ($precip$iconEmoji)"
        }

        val bigText = "$title\n$metrics\n\n$hourlyItems"

        val pendingIntent = weatherNotificationIntent(context, NOTIFICATION_ID)

        val smallIconRes = de.mm20.launcher2.base.R.drawable.ic_glyph_weather
        val compact = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_compact).apply {
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_temp, tempStr)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_condition, current.condition.ifBlank { minMaxStr })
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_location, locationName)
        }
        val expanded = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_expanded).apply {
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_temp, tempStr)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_condition, current.condition.ifBlank { minMaxStr })
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_location, locationName)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_metrics, metrics)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_hourly, hourlyItems)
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


internal fun weatherNotificationIntent(context: Context, requestCode: Int): PendingIntent {
    val launchIntent = Intent(
        Intent.ACTION_VIEW, null, context,
        Class.forName(de.mm20.launcher2.applock.SettingsDeepLinkContract.ACTIVITY_CLASS_NAME),
    ).apply {
        putExtra(
            de.mm20.launcher2.applock.SettingsDeepLinkContract.EXTRA_ROUTE,
            de.mm20.launcher2.applock.SettingsDeepLinkContract.ROUTE_WEATHER,
        )
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return PendingIntent.getActivity(context, requestCode, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
