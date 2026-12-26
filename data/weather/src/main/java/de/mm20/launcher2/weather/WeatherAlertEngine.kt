package de.mm20.launcher2.weather

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import kotlin.math.roundToInt

enum class SevereWeatherAlertType {
    THUNDERSTORM,
    HAIL,
    HEAVY_RAIN,
    RAIN,
    SNOW,
    HEATWAVE,
    FREEZE,
    HIGH_WIND,
}

enum class SevereWeatherAlertSeverity {
    ADVISORY,
    WARNING,
    SEVERE,
}

data class SevereWeatherAlert(
    val type: SevereWeatherAlertType,
    val severity: SevereWeatherAlertSeverity,
    val title: String,
    val description: String,
    val location: String,
)

/**
 * Evaluates upcoming forecasts for severe weather and precipitation events
 * (thunderstorms, hail, rain, snow, heatwave, freeze, high winds) and
 * dispatches configurable notifications with optional vibration.
 */
object WeatherAlertEngine {
    private const val PREFS_NAME = "telos_weather_alerts"
    private const val KEY_NOTIF_ENABLED = "alerts_notification_enabled"
    private const val KEY_VIBRATION_ENABLED = "alerts_vibration_enabled"
    private const val KEY_LAST_SIGNATURE = "alerts_last_signature"
    private const val KEY_LAST_NOTIFIED_MS = "alerts_last_notified_ms"

    private const val CHANNEL_ID = "telos_weather_alerts_v1"
    private const val ALERT_NOTIFICATION_ID = 735092
    private const val COOLDOWN_MS = 3L * 60L * 60L * 1000L // 3 hours
    private const val KELVIN_OFFSET = 273.15

    fun isNotificationEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIF_ENABLED, true)

    fun setNotificationEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NOTIF_ENABLED, enabled).apply()
        if (!enabled) {
            context.getSystemService(NotificationManager::class.java)?.cancel(ALERT_NOTIFICATION_ID)
        }
    }

    fun isVibrationEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VIBRATION_ENABLED, false)

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply()
    }

    fun evaluateAlerts(
        forecasts: List<Forecast>,
        windowHours: Int = 6,
        context: Context? = null,
    ): List<SevereWeatherAlert> {
        if (forecasts.isEmpty()) return emptyList()
        val window = forecasts.take(windowHours.coerceAtLeast(1))
        val location = window.first().location.ifBlank {
            context?.getString(I18nR.string.widget_name_weather) ?: "Weather"
        }
        val alerts = mutableListOf<SevereWeatherAlert>()

        val hasHail = window.any {
            it.icon == Forecast.HAIL ||
                it.condition.contains("hail", ignoreCase = true) ||
                it.condition.contains("χαλάζ", ignoreCase = true)
        }
        if (hasHail) {
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.HAIL,
                severity = SevereWeatherAlertSeverity.SEVERE,
                title = context?.getString(I18nR.string.telos_weather_alert_hail_title, location)
                    ?: "Hail Warning · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_hail_desc)
                    ?: "Hail is expected in the next few hours. Protect vehicles and stay indoors.",
                location = location,
            )
        }

        val hasStorm = window.any {
            it.icon == Forecast.THUNDERSTORM ||
                it.icon == Forecast.HEAVY_THUNDERSTORM ||
                it.icon == Forecast.HEAVY_THUNDERSTORM_WITH_RAIN
        }
        if (hasStorm) {
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.THUNDERSTORM,
                severity = SevereWeatherAlertSeverity.SEVERE,
                title = context?.getString(I18nR.string.telos_weather_alert_storm_title, location)
                    ?: "Thunderstorm Alert · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_storm_desc)
                    ?: "Thunderstorm activity expected soon. Avoid exposed areas.",
                location = location,
            )
        }

        val maxTempC = window.maxOf { it.temperature - KELVIN_OFFSET }
        if (maxTempC >= 36.0) {
            val deg = maxTempC.roundToInt()
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.HEATWAVE,
                severity = if (maxTempC >= 40.0) SevereWeatherAlertSeverity.SEVERE else SevereWeatherAlertSeverity.WARNING,
                title = context?.getString(I18nR.string.telos_weather_alert_heat_title, deg, location)
                    ?: "Heatwave Alert (${deg}°C) · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_heat_desc)
                    ?: "High temperatures ahead. Stay hydrated and avoid midday sun.",
                location = location,
            )
        }

        val minTempC = window.minOf { it.temperature - KELVIN_OFFSET }
        if (minTempC <= 0.0) {
            val deg = minTempC.roundToInt()
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.FREEZE,
                severity = if (minTempC <= -4.0) SevereWeatherAlertSeverity.SEVERE else SevereWeatherAlertSeverity.WARNING,
                title = context?.getString(I18nR.string.telos_weather_alert_freeze_title, deg, location)
                    ?: "Freeze Alert (${deg}°C) · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_freeze_desc)
                    ?: "Sub-zero temperatures expected. Watch for icy roads and frost.",
                location = location,
            )
        }

        val maxWindKmh = window.mapNotNull { it.windSpeed }.maxOrNull()?.times(3.6) ?: 0.0
        if (maxWindKmh >= 50.0) {
            val kmh = maxWindKmh.roundToInt()
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.HIGH_WIND,
                severity = if (maxWindKmh >= 75.0) SevereWeatherAlertSeverity.SEVERE else SevereWeatherAlertSeverity.WARNING,
                title = context?.getString(I18nR.string.telos_weather_alert_wind_title, kmh, location)
                    ?: "High Wind Warning ($kmh km/h) · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_wind_desc)
                    ?: "Strong winds expected. Secure loose outdoor objects.",
                location = location,
            )
        }

        val hasSnow = window.any {
            it.icon == Forecast.SNOW || it.icon == Forecast.SLEET
        }
        if (hasSnow) {
            alerts += SevereWeatherAlert(
                type = SevereWeatherAlertType.SNOW,
                severity = SevereWeatherAlertSeverity.WARNING,
                title = context?.getString(I18nR.string.telos_weather_alert_snow_title, location)
                    ?: "Snow Alert · $location",
                description = context?.getString(I18nR.string.telos_weather_alert_snow_desc)
                    ?: "Snow or sleet expected in the upcoming hours.",
                location = location,
            )
        }

        val maxPrecipProb = window.mapNotNull { it.precipProbability }.maxOrNull() ?: 0
        val maxPrecipMm = window.mapNotNull { it.precipitation }.maxOrNull() ?: 0.0
        val hasRainIcon = window.any {
            it.icon == Forecast.RAIN || it.icon == Forecast.LIGHT_RAIN || it.icon == Forecast.HEAVY_RAIN
        }
        if (!hasStorm && !hasSnow && !hasHail && (maxPrecipProb >= 65 || maxPrecipMm >= 2.0 || hasRainIcon)) {
            val heavy = maxPrecipMm >= 7.5 || maxPrecipProb >= 85
            alerts += SevereWeatherAlert(
                type = if (heavy) SevereWeatherAlertType.HEAVY_RAIN else SevereWeatherAlertType.RAIN,
                severity = if (heavy) SevereWeatherAlertSeverity.WARNING else SevereWeatherAlertSeverity.ADVISORY,
                title = if (heavy) {
                    context?.getString(I18nR.string.telos_weather_alert_heavy_rain_title, location)
                        ?: "Heavy Rain Expected · $location"
                } else {
                    context?.getString(I18nR.string.telos_weather_alert_rain_title, maxPrecipProb, location)
                        ?: "Rain Alert ($maxPrecipProb%) · $location"
                },
                description = context?.getString(I18nR.string.telos_weather_alert_rain_desc, windowHours)
                    ?: "Bring an umbrella — precipitation is likely within the next $windowHours hours.",
                location = location,
            )
        }

        return alerts.sortedByDescending { it.severity.ordinal }
    }

    fun maybeNotify(context: Context, forecasts: List<Forecast>, openIntent: PendingIntent): List<SevereWeatherAlert> {
        val alerts = evaluateAlerts(forecasts, context = context)
        if (alerts.isEmpty() || !isNotificationEnabled(context)) return alerts
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return alerts

        val top = alerts.first()
        val signature = "${top.location}:${top.type.name}"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastSig = prefs.getString(KEY_LAST_SIGNATURE, null)
        val lastTime = prefs.getLong(KEY_LAST_NOTIFIED_MS, 0L)
        if (signature == lastSig && (now - lastTime) < COOLDOWN_MS) {
            return alerts
        }

        val manager = context.getSystemService(NotificationManager::class.java) ?: return alerts
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(I18nR.string.telos_weather_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(I18nR.string.telos_weather_alert_channel_desc)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }

        val vibrate = isVibrationEnabled(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(BaseR.drawable.ic_glyph_weather)
            .setContentTitle(top.title)
            .setContentText(top.description)
            .setStyle(NotificationCompat.BigTextStyle().bigText(top.description))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .apply {
                if (vibrate) {
                    setVibrate(longArrayOf(0L, 220L, 120L, 220L))
                } else {
                    setSilent(true)
                }
            }
            .build()

        manager.notify(ALERT_NOTIFICATION_ID, notification)
        if (vibrate) {
            triggerVibration(context)
        }
        prefs.edit()
            .putString(KEY_LAST_SIGNATURE, signature)
            .putLong(KEY_LAST_NOTIFIED_MS, now)
            .apply()
        return alerts
    }

    private fun triggerVibration(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 200L, 100L, 200L), -1))
        }
    }
}
