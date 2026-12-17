package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.weather.DailyForecast
import java.time.Instant
import java.time.ZoneId

/** Keep the whole current day (including its earlier readings) and all later available days. */
internal fun dailyForecastWindow(days: List<DailyForecast>, currentTimestamp: Long?, zone: ZoneId): List<DailyForecast> {
    if (currentTimestamp == null) return emptyList()
    val currentDate = Instant.ofEpochMilli(currentTimestamp).atZone(zone).toLocalDate()
    return days.filter { !Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate().isBefore(currentDate) }
        .sortedBy { it.timestamp }
}
