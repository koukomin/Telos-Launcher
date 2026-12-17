package de.mm20.launcher2.weather

import de.mm20.launcher2.base.R as BaseR

/** Keep the hourly columns legible as Android text size increases. */
internal fun notificationHourCount(widthDp: Int, fontScale: Float): Int {
    val width = if (widthDp > 0) widthDp else 320
    val scale = fontScale.takeIf { it.isFinite() && it >= 1f } ?: 1f
    return ((width - 112).coerceAtLeast(0) / (52f * scale)).toInt().coerceIn(2, 6)
}

internal fun notificationWeatherIcon(icon: Int, night: Boolean): Int = when (icon) {
    Forecast.CLEAR -> if (night) BaseR.drawable.dark_mode_24px else BaseR.drawable.sunny_20px
    Forecast.LIGHT_RAIN, Forecast.RAIN, Forecast.HEAVY_RAIN, Forecast.SLEET -> BaseR.drawable.rainy_20px
    Forecast.SNOW, Forecast.EXTREME_COLD, Forecast.HAIL -> BaseR.drawable.ac_unit_24px
    Forecast.THUNDER, Forecast.THUNDERSTORM -> BaseR.drawable.bolt_24px
    else -> BaseR.drawable.cloud_20px
}
