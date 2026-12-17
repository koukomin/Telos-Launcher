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
        val summaryLine = listOfNotNull(minMaxStr, humidity).joinToString(" | ")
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
        val expanded = android.widget.RemoteViews(context.packageName, de.mm20.launcher2.weather.R.layout.weather_notification_expanded).apply {
            setImageViewResource(de.mm20.launcher2.weather.R.id.weather_notif_icon, notificationWeatherIcon(current.icon, current.night))
            setContentDescription(de.mm20.launcher2.weather.R.id.weather_notif_icon, current.condition)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_title, title)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_summary, conditionLine)
            setTextViewText(de.mm20.launcher2.weather.R.id.weather_notif_metrics, metrics)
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
