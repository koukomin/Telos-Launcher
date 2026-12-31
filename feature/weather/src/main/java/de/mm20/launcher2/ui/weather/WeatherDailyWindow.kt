package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.weather.DailyForecast
import de.mm20.launcher2.weather.Forecast
import java.time.Instant
import java.time.ZoneId

/** Keep the whole current day (including its earlier readings) and all later available days. */
internal fun dailyForecastWindow(days: List<DailyForecast>, currentTimestamp: Long?, zone: ZoneId): List<DailyForecast> {
    if (currentTimestamp == null) return emptyList()
    val currentDate = Instant.ofEpochMilli(currentTimestamp).atZone(zone).toLocalDate()
    return days.filter { !Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate().isBefore(currentDate) }
        .sortedBy { it.timestamp }
}

internal fun forecastPeriods(hours: List<Forecast>): List<List<Forecast>> {
    val periods = mutableListOf<MutableList<Forecast>>()
    for (hour in hours.sortedBy { it.timestamp }) {
        if (periods.lastOrNull()?.last()?.night != hour.night) periods.add(mutableListOf())
        periods.last().add(hour)
    }
    return periods
}
